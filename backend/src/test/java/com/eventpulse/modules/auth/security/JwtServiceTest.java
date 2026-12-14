package com.eventpulse.modules.auth.security;

import com.eventpulse.modules.auth.domain.Role;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String TEST_SECRET =
            "test-jwt-secret-key-must-be-at-least-64-characters-long-for-hs256-signing-2026";

    @Test
    void generatesAndParsesValidJwtToken() {
        Instant now = Instant.parse("2026-12-12T10:00:00Z");
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
        JwtService jwtService = new JwtService(TEST_SECRET, 900, fixedClock);

        UUID userId = UUID.randomUUID();
        String token = jwtService.generateAccessToken(userId, "alice@eventpulse.dev", "Alice", Role.USER);

        var parsed = jwtService.parseAndValidate(token);
        assertThat(parsed).isPresent();
        assertThat(parsed.get().id()).isEqualTo(userId);
        assertThat(parsed.get().email()).isEqualTo("alice@eventpulse.dev");
        assertThat(parsed.get().fullName()).isEqualTo("Alice");
        assertThat(parsed.get().role()).isEqualTo(Role.USER);
    }

    @Test
    void rejectsExpiredJwtToken() {
        Instant issuedAt = Instant.parse("2026-12-12T10:00:00Z");
        JwtService issuer = new JwtService(TEST_SECRET, 900, Clock.fixed(issuedAt, ZoneOffset.UTC));
        String token = issuer.generateAccessToken(UUID.randomUUID(), "alice@eventpulse.dev", "Alice", Role.USER);

        Clock laterClock = Clock.fixed(issuedAt.plusSeconds(905), ZoneOffset.UTC);
        JwtService validator = new JwtService(TEST_SECRET, 900, laterClock);

        assertThat(validator.parseAndValidate(token)).isEmpty();
    }

    @Test
    void rejectsTamperedOrInvalidJwtToken() {
        JwtService jwtService = new JwtService(TEST_SECRET, 900, Clock.systemUTC());
        String token = jwtService.generateAccessToken(UUID.randomUUID(), "alice@eventpulse.dev", "Alice", Role.ADMIN);
        String tampered = token.substring(0, token.length() - 4) + "abcd";

        assertThat(jwtService.parseAndValidate(tampered)).isEmpty();
        assertThat(jwtService.parseAndValidate("not.a.jwt")).isEmpty();
    }

    @Test
    void rejectsPlaceholderSecretInProdProfile() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        prodEnv.setActiveProfiles("prod");
        String placeholder = "change-this-production-placeholder-secret-that-is-over-64-bytes-long-for-hs256";

        assertThatThrownBy(() -> new JwtService(placeholder, 900, Clock.systemUTC(), prodEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("placeholder");

        String lowEntropyRepeated = "a".repeat(64);
        assertThatThrownBy(() -> new JwtService(lowEntropyRepeated, 900, Clock.systemUTC(), prodEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("insufficient entropy");

        String lowEntropyCycle = "01234567".repeat(8);
        assertThatThrownBy(() -> new JwtService(lowEntropyCycle, 900, Clock.systemUTC(), prodEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("insufficient entropy");

        String strongProdSecret = "K8mP2vR9xQ4zW7nB5cT1yH6jD3fG0sL9aE2uI5oP8wM4qN7rZ1xC6vB3nM9kL2jH";
        JwtService prodService = new JwtService(strongProdSecret, 900, Clock.systemUTC(), prodEnv);
        assertThat(prodService.generateAccessToken(UUID.randomUUID(), "alice@eventpulse.dev", "Alice", Role.USER))
                .isNotBlank();
    }
}
