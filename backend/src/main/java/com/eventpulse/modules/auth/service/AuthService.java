package com.eventpulse.modules.auth.service;

import com.eventpulse.common.exception.AccountLockedException;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.modules.auth.domain.RefreshToken;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.dto.AuthResponse;
import com.eventpulse.modules.auth.dto.LoginRequest;
import com.eventpulse.modules.auth.dto.RegisterRequest;
import com.eventpulse.modules.auth.dto.UserSummaryResponse;
import com.eventpulse.modules.auth.repository.RefreshTokenRepository;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.auth.security.JwtService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;
    private final long refreshTokenTtlDays;
    private final Counter authFailuresCounter;
    private final Counter authLockoutsCounter;
    private final Counter authTokenReuseCounter;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            Clock clock,
            long refreshTokenTtlDays
    ) {
        this(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                clock,
                refreshTokenTtlDays,
                new SimpleMeterRegistry()
        );
    }

    @Autowired
    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            Clock clock,
            @Value("${app.jwt.refresh-token-ttl-days:7}") long refreshTokenTtlDays,
            MeterRegistry meterRegistry
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.clock = clock;
        this.refreshTokenTtlDays = refreshTokenTtlDays;
        this.authFailuresCounter = Counter.builder("eventpulse.auth.failures")
                .description("Failed authentication attempts")
                .register(meterRegistry);
        this.authLockoutsCounter = Counter.builder("eventpulse.auth.lockouts")
                .description("Account lockouts triggered or enforced")
                .register(meterRegistry);
        this.authTokenReuseCounter = Counter.builder("eventpulse.auth.token_reuse")
                .description("Revoked refresh token reuse detections")
                .register(meterRegistry);
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthResult register(RegisterRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BusinessConflictException("An account with this email is already registered.");
        }

        User user = new User(
                request.fullName().trim(),
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                Role.USER
        );
        User savedUser = userRepository.save(user);
        log.info("Registered new userId={} role={}", savedUser.getId(), savedUser.getRole());
        return issueAuthTokens(savedUser);
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, AccountLockedException.class})
    public AuthResult login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        OffsetDateTime now = OffsetDateTime.now(clock);

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> {
                    authFailuresCounter.increment();
                    log.warn("Failed login attempt for unknown email");
                    return new BadCredentialsException("Invalid email or password.");
                });

        if (user.isLocked(now)) {
            authLockoutsCounter.increment();
            long secondsRemaining = Math.max(1L, Duration.between(now, user.getLockedUntil()).getSeconds());
            log.warn("Blocked login for locked userId={}", user.getId());
            throw new AccountLockedException(
                    "Account temporarily locked due to repeated failed login attempts.",
                    secondsRemaining
            );
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            user.recordFailedLogin(now, MAX_FAILED_ATTEMPTS, LOCK_DURATION);
            authFailuresCounter.increment();
            if (user.isLocked(now)) {
                authLockoutsCounter.increment();
            }
            log.warn("Failed password check for userId={} attempts={}", user.getId(), user.getFailedLoginAttempts());
            throw new BadCredentialsException("Invalid email or password.");
        }

        user.resetLoginFailures();
        log.info("Successful login for userId={}", user.getId());
        return issueAuthTokens(user);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResult refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BadCredentialsException("Refresh token is missing.");
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        String tokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);

        RefreshToken storedToken = refreshTokenRepository.findWithUserByTokenHash(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token."));

        if (storedToken.isRevoked()) {
            // Token reuse indicates potential theft: revoke all active sessions for this user.
            authTokenReuseCounter.increment();
            refreshTokenRepository.revokeAllActiveByUserId(storedToken.getUser().getId(), now);
            log.warn("Refresh token reuse detected for userId={}; revoked all active sessions",
                    storedToken.getUser().getId());
            throw new BadCredentialsException("Refresh token has already been used.");
        }

        if (!storedToken.isActive(now)) {
            throw new BadCredentialsException("Refresh token has expired.");
        }

        storedToken.revoke(now);
        return issueAuthTokens(storedToken.getUser());
    }

    @Transactional(rollbackFor = Exception.class)
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String tokenHash = TokenHashUtil.sha256Hex(rawRefreshToken);
        refreshTokenRepository.findWithUserByTokenHash(tokenHash)
                .ifPresent(token -> token.revoke(OffsetDateTime.now(clock)));
    }

    private AuthResult issueAuthTokens(User user) {
        String accessToken = jwtService.generateAccessToken(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole()
        );
        String rawRefreshToken = TokenHashUtil.generateOpaqueToken();
        OffsetDateTime now = OffsetDateTime.now(clock);

        RefreshToken refreshToken = new RefreshToken(
                user,
                TokenHashUtil.sha256Hex(rawRefreshToken),
                now.plusDays(refreshTokenTtlDays),
                now
        );
        refreshTokenRepository.save(refreshToken);

        AuthResponse response = new AuthResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessTokenTtlSeconds(),
                new UserSummaryResponse(user.getId(), user.getFullName(), user.getEmail(), user.getRole())
        );
        return new AuthResult(response, rawRefreshToken);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
