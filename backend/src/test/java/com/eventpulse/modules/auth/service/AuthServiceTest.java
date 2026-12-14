package com.eventpulse.modules.auth.service;

import com.eventpulse.common.exception.AccountLockedException;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.modules.auth.domain.RefreshToken;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.dto.LoginRequest;
import com.eventpulse.modules.auth.dto.RegisterRequest;
import com.eventpulse.modules.auth.repository.RefreshTokenRepository;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.auth.security.JwtService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private JwtService jwtService;
    private Clock fixedClock;
    private SimpleMeterRegistry meterRegistry;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        meterRegistry = new SimpleMeterRegistry();
        jwtService = new JwtService(
                "test-jwt-secret-key-must-be-at-least-64-characters-long-for-hs256-signing-2026",
                900,
                fixedClock
        );
        authService = new AuthService(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                fixedClock,
                7,
                meterRegistry
        );
    }

    @Test
    void registersNewUserWithUserRoleAndHashedRefreshToken() {
        RegisterRequest request = new RegisterRequest("Alice Craft", "Alice@Example.com", "StrongPass123!");
        when(userRepository.existsByEmailIgnoreCase("alice@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("$2a$12$encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", UUID.randomUUID());
            return u;
        });

        AuthResult result = authService.register(request);

        assertThat(result.response().accessToken()).isNotBlank();
        assertThat(result.response().tokenType()).isEqualTo("Bearer");
        assertThat(result.response().user().role()).isEqualTo(Role.USER);
        assertThat(result.response().user().email()).isEqualTo("alice@example.com");
        assertThat(result.rawRefreshToken()).isNotBlank();

        ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());
        assertThat(tokenCaptor.getValue().getTokenHash()).hasSize(64);
        assertThat(tokenCaptor.getValue().getTokenHash()).isNotEqualTo(result.rawRefreshToken());
    }

    @Test
    void rejectsDuplicateEmailDuringRegistration() {
        when(userRepository.existsByEmailIgnoreCase("alice@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("Alice", "Alice@example.com", "StrongPass123!")))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("already registered");
    }

    @Test
    void loginResetsFailuresAndReturnsTokensOnValidCredentials() {
        User user = new User("Alice", "alice@example.com", "$2a$12$encoded", Role.USER);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        user.recordFailedLogin(OffsetDateTime.now(fixedClock).minusMinutes(5), 5, Duration.ofMinutes(15));

        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("StrongPass123!", "$2a$12$encoded")).thenReturn(true);

        AuthResult result = authService.login(new LoginRequest("Alice@example.com", "StrongPass123!"));

        assertThat(result.response().accessToken()).isNotBlank();
        assertThat(user.getFailedLoginAttempts()).isZero();
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void loginIncrementsFailureCountAndLocksAfterThreshold() {
        User user = new User("Alice", "alice@example.com", "$2a$12$encoded", Role.USER);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        OffsetDateTime now = OffsetDateTime.now(fixedClock);
        for (int i = 0; i < 4; i++) {
            user.recordFailedLogin(now.minusMinutes(1), 5, Duration.ofMinutes(15));
        }

        when(userRepository.findByEmailIgnoreCase("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "$2a$12$encoded")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("alice@example.com", "wrong")))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(user.isLocked(now)).isTrue();
        assertThat(meterRegistry.counter("eventpulse.auth.failures").count()).isEqualTo(1.0);
        assertThat(meterRegistry.counter("eventpulse.auth.lockouts").count()).isEqualTo(1.0);

        assertThatThrownBy(() -> authService.login(new LoginRequest("alice@example.com", "StrongPass123!")))
                .isInstanceOf(AccountLockedException.class);
        assertThat(meterRegistry.counter("eventpulse.auth.lockouts").count()).isEqualTo(2.0);
    }

    @Test
    void refreshRotatesTokenAndRevokesAllTokensOnReuseAttack() {
        User user = new User("Alice", "alice@example.com", "$2a$12$encoded", Role.USER);
        UUID userId = UUID.randomUUID();
        ReflectionTestUtils.setField(user, "id", userId);
        OffsetDateTime now = OffsetDateTime.now(fixedClock);

        String rawToken = "sample-raw-refresh-token";
        RefreshToken activeToken = new RefreshToken(user, TokenHashUtil.sha256Hex(rawToken), now.plusDays(7), now.minusDays(1));
        when(refreshTokenRepository.findWithUserByTokenHash(TokenHashUtil.sha256Hex(rawToken)))
                .thenReturn(Optional.of(activeToken));

        AuthResult refreshed = authService.refresh(rawToken);
        assertThat(activeToken.isRevoked()).isTrue();
        assertThat(refreshed.rawRefreshToken()).isNotEqualTo(rawToken);
        assertThat(refreshed.response().accessToken()).isNotBlank();

        // Reusing already-revoked token must trigger theft protection
        assertThatThrownBy(() -> authService.refresh(rawToken))
                .isInstanceOf(BadCredentialsException.class);
        verify(refreshTokenRepository).revokeAllActiveByUserId(userId, now);
        assertThat(meterRegistry.counter("eventpulse.auth.token_reuse").count()).isEqualTo(1.0);
    }

    @Test
    void logoutRevokesTokenDirectlyAndSkipsBlankTokens() {
        authService.logout(null);
        authService.logout("   ");
        verify(refreshTokenRepository, org.mockito.Mockito.never()).revokeByTokenHash(any(), any());

        String rawToken = "logout-refresh-token";
        authService.logout(rawToken);
        verify(refreshTokenRepository).revokeByTokenHash(TokenHashUtil.sha256Hex(rawToken), OffsetDateTime.now(fixedClock));
    }
}
