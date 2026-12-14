package com.eventpulse.modules.auth.security;

import com.eventpulse.common.config.ProductionConfigurationValidator;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Auth & Production Security Combinatorial Matrix")
class AuthSecurityMatrixTest {

    private static final String BASE_TEST_SECRET =
            "K8mP2vR9xQ4zW7nB5cT1yH6jD3fG0sL9aE2uI5oP8wM4qN7rZ1xC6vB3nM9kL2jH";
    private static final String OTHER_SIGNING_SECRET =
            "Z9xY8wV7uT6sR5qP4oN3mL2kJ1iH0gF9eD8cB7aZ6yX5wV4uT3sR2qP1oN0mL9kJ8";
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-15T12:00:00Z"), ZoneOffset.UTC);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static MockEnvironment prodEnv() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        return env;
    }

    static Stream<Arguments> shortJwtSecrets() {
        List<Arguments> cases = new ArrayList<>();
        cases.add(Arguments.of("null-secret", null));
        cases.add(Arguments.of("empty-secret", ""));
        cases.add(Arguments.of("1-byte", "x"));
        cases.add(Arguments.of("31-bytes", "a".repeat(31)));
        cases.add(Arguments.of("32-bytes", "a".repeat(32)));
        cases.add(Arguments.of("63-ascii-bytes", "K8mP2vR9xQ4zW7nB5cT1yH6jD3fG0sL9aE2uI5oP8wM4qN7rZ1xC6vB3nM9kL2j"));
        // Multi-byte UTF-8 boundary: 21 * 3 bytes = 63 UTF-8 bytes despite multi-byte characters
        cases.add(Arguments.of("63-utf8-bytes-cjk", "密".repeat(21)));
        cases.add(Arguments.of("62-utf8-bytes-accented", "é".repeat(31)));
        cases.add(Arguments.of("60-utf8-bytes-emoji", "\uD83D\uDD10".repeat(15)));
        return cases.stream();
    }

    @ParameterizedTest(name = "short secret rejected: {0}")
    @MethodSource("shortJwtSecrets")
    void jwtServiceRejectsShortByteSecretsInAllProfiles(String label, String candidateSecret) {
        assertThatThrownBy(() -> new JwtService(candidateSecret, 900, FIXED_CLOCK))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("64 bytes");
    }

    static Stream<Arguments> prodInvalidSecrets() {
        List<Arguments> cases = new ArrayList<>();
        List<String> placeholders = List.of(
                "change-this", "changeme", "dev-only", "example",
                "replace-with", "replace_with", "placeholder",
                "insecure", "default-secret", "test-secret"
        );
        String randomSuffix = "K8mP2vR9xQ4zW7nB5cT1yH6jD3fG0sL9aE2uI5oP8wM4qN7rZ1xC6vB3";
        for (String marker : placeholders) {
            cases.add(Arguments.of("prefix-" + marker, marker + "-" + randomSuffix));
            cases.add(Arguments.of("upper-" + marker, marker.toUpperCase(Locale.ROOT) + "-" + randomSuffix));
            cases.add(Arguments.of("suffix-" + marker, randomSuffix + "-" + marker));
        }

        // Low distinct characters (< 10) across >= 64 bytes
        for (int distinct = 1; distinct <= 9; distinct++) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 72; i++) {
                sb.append((char) ('A' + (i % distinct)));
            }
            cases.add(Arguments.of("low-distinct-" + distinct, sb.toString()));
        }

        // >= 10 distinct characters but skewed frequency (< 3.2 bits/char Shannon entropy)
        for (int skewedTail : List.of(9, 10, 11, 12, 13, 14, 15, 16)) {
            String tail = "0123456789ABCDEF".substring(0, skewedTail);
            String skewed = "X".repeat(140) + tail;
            cases.add(Arguments.of("skewed-entropy-tail-" + skewedTail, skewed));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "prod weak secret rejected: {0}")
    @MethodSource("prodInvalidSecrets")
    void jwtServiceRejectsPlaceholdersAndLowEntropyInProd(String label, String secret) {
        MockEnvironment env = prodEnv();
        assertThatThrownBy(() -> new JwtService(secret, 900, FIXED_CLOCK, env))
                .isInstanceOf(IllegalStateException.class);
    }

    static Stream<Arguments> strongProdSecretsAndClaims() {
        List<Arguments> cases = new ArrayList<>();
        List<String> strongSecrets = List.of(
                BASE_TEST_SECRET,
                OTHER_SIGNING_SECRET,
                "Qm9wL3kR7vN2xP5zT8bW1cY4hJ6mF0sD9gA3uE2iO7pL5qN8rZ1vX4cB6nM9kH2jW",
                "9fA2!kP8#vR3$zW6%nB1^cT4&yH7*jD0(fG5)sL9_aE2+uI8=oP3-wM6~qN1`rZ4?",
                "密A9#kP2vR7!xQ4zW8nB5cT1yH6jD3fG0sL9aE2uI5oP8wM4qN7rZ1xC6vB3nM9kL2",
                BASE_TEST_SECRET + "ExtraEntropy9876543210!@#$%^&*()",
                "x7K9mP2vR4qW8nB3cT6yH1jD5fG0sL9aE2uI4oP7wM3qN8rZ2xC5vB9nM1kL6jH4"
        );
        int idx = 0;
        for (String secret : strongSecrets) {
            for (Role role : Role.values()) {
                for (long ttl : new long[]{60L, 900L}) {
                    idx++;
                    cases.add(Arguments.of("case-" + idx + "-" + role + "-ttl-" + ttl, secret, role, ttl));
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "strong secret roundtrip: {0}")
    @MethodSource("strongProdSecretsAndClaims")
    void jwtServiceAcceptsStrongProdSecretsAndPreservesClaims(
            String label,
            String secret,
            Role role,
            long ttlSeconds
    ) {
        JwtService service = new JwtService(secret, ttlSeconds, FIXED_CLOCK, prodEnv());
        UUID userId = UUID.randomUUID();
        String email = "user." + Math.abs(label.hashCode()) + "@eventpulse.dev";
        String fullName = "User " + role.name();

        String token = service.generateAccessToken(userId, email, fullName, role);
        Optional<AuthenticatedUser> parsed = service.parseAndValidate(token);

        assertThat(parsed).isPresent();
        assertThat(parsed.get().id()).isEqualTo(userId);
        assertThat(parsed.get().email()).isEqualTo(email);
        assertThat(parsed.get().fullName()).isEqualTo(fullName);
        assertThat(parsed.get().role()).isEqualTo(role);
        assertThat(service.getAccessTokenTtlSeconds()).isEqualTo(ttlSeconds);
    }

    static Stream<Arguments> jwtExpiryAndTamperCases() {
        List<Arguments> cases = new ArrayList<>();
        for (long ttl : new long[]{30L, 60L, 300L, 900L, 3600L}) {
            cases.add(Arguments.of("valid-at-issue-ttl-" + ttl, ttl, 0L, true));
            cases.add(Arguments.of("valid-mid-life-ttl-" + ttl, ttl, ttl / 2, true));
            cases.add(Arguments.of("valid-1s-before-exp-ttl-" + ttl, ttl, ttl - 1, true));
            cases.add(Arguments.of("expired-1s-after-exp-ttl-" + ttl, ttl, ttl + 1, false));
            cases.add(Arguments.of("expired-far-future-ttl-" + ttl, ttl, ttl + 86400L, false));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "jwt expiry boundary: {0}")
    @MethodSource("jwtExpiryAndTamperCases")
    void jwtServiceRespectsExactClockExpiryBoundaries(
            String label,
            long ttlSeconds,
            long elapsedSeconds,
            boolean expectedValid
    ) {
        Instant issuedAt = Instant.parse("2026-12-15T12:00:00Z");
        JwtService issuer = new JwtService(BASE_TEST_SECRET, ttlSeconds, Clock.fixed(issuedAt, ZoneOffset.UTC));
        String token = issuer.generateAccessToken(UUID.randomUUID(), "clock@eventpulse.dev", "Clock User", Role.USER);

        JwtService verifier = new JwtService(
                BASE_TEST_SECRET,
                ttlSeconds,
                Clock.fixed(issuedAt.plusSeconds(elapsedSeconds), ZoneOffset.UTC)
        );
        assertThat(verifier.parseAndValidate(token).isPresent()).isEqualTo(expectedValid);
    }

    static Stream<Arguments> malformedOrInvalidJwtTokens() {
        JwtService mainService = new JwtService(BASE_TEST_SECRET, 900, FIXED_CLOCK);
        JwtService otherService = new JwtService(OTHER_SIGNING_SECRET, 900, FIXED_CLOCK);
        String valid = mainService.generateAccessToken(UUID.randomUUID(), "a@b.dev", "A B", Role.USER);
        String[] parts = valid.split("\\.");

        var key = Keys.hmacShaKeyFor(BASE_TEST_SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now(FIXED_CLOCK);

        String nonUuidSub = Jwts.builder()
                .subject("not-a-uuid")
                .claim("email", "a@b.dev")
                .claim("name", "A B")
                .claim("role", "USER")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        String badRole = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("email", "a@b.dev")
                .claim("name", "A B")
                .claim("role", "SUPERUSER")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        String missingRole = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("email", "a@b.dev")
                .claim("name", "A B")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        String algNoneHeader = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));

        return Stream.of(
                Arguments.of("null-token", null),
                Arguments.of("empty-token", ""),
                Arguments.of("whitespace-token", "   \t "),
                Arguments.of("single-segment", "abc"),
                Arguments.of("two-segments", parts[0] + "." + parts[1]),
                Arguments.of("alg-none-unsigned", algNoneHeader + "." + parts[1] + "."),
                Arguments.of("wrong-signing-key", otherService.generateAccessToken(UUID.randomUUID(), "a@b.dev", "A B", Role.USER)),
                Arguments.of("tampered-payload", parts[0] + "." + parts[1].substring(0, parts[1].length() - 2) + "ZZ." + parts[2]),
                Arguments.of("tampered-signature", parts[0] + "." + parts[1] + "." + parts[2].substring(0, parts[2].length() - 2) + "AA"),
                Arguments.of("non-uuid-subject", nonUuidSub),
                Arguments.of("invalid-role-claim", badRole),
                Arguments.of("missing-role-claim", missingRole)
        );
    }

    @ParameterizedTest(name = "invalid JWT rejected safely: {0}")
    @MethodSource("malformedOrInvalidJwtTokens")
    void jwtServiceRejectsMalformedAndUntrustedTokens(String label, String token) {
        JwtService verifier = new JwtService(BASE_TEST_SECRET, 900, FIXED_CLOCK);
        assertThat(verifier.parseAndValidate(token)).isEmpty();
    }

    static Stream<Arguments> cookieOriginValidationMatrix() {
        List<Arguments> cases = new ArrayList<>();
        List<String> protectedPaths = List.of(
                "/api/auth/refresh",
                "/api/auth/refresh/",
                "/api/auth/logout",
                "/api/auth/logout/"
        );
        List<String> unprotectedPaths = List.of("/api/auth/login", "/api/auth/register", "/api/events");

        // 1. Non-POST methods bypass cookie filter
        for (String path : protectedPaths) {
            for (String method : List.of("GET", "PUT", "DELETE", "PATCH", "OPTIONS")) {
                cases.add(Arguments.of(
                        method + " " + path + " even cross-site",
                        method, path, "cross-site", "https://evil.com", null, 200
                ));
            }
        }

        // 2. Unprotected POST paths bypass cookie origin filter
        for (String path : unprotectedPaths) {
            cases.add(Arguments.of(
                    "POST " + path + " evil origin",
                    "POST", path, "cross-site", "https://evil.com", null, 200
            ));
        }

        // 3. Protected POST paths with Sec-Fetch-Site: cross-site always blocked (403)
        for (String path : protectedPaths) {
            for (String fetchSite : List.of("cross-site", "CROSS-SITE", " Cross-Site ")) {
                cases.add(Arguments.of(
                        "POST " + path + " " + fetchSite.trim() + " with trusted origin",
                        "POST", path, fetchSite, "https://app.eventpulse.dev", null, 403
                ));
            }
        }

        // 4. Trusted Origins allowed on protected POST paths
        List<String> trustedOrigins = List.of(
                "https://app.eventpulse.dev",
                "HTTPS://APP.EVENTPULSE.DEV",
                "https://app.eventpulse.dev:443",
                "http://localhost:5173",
                "http://localhost:5173/",
                "http://127.0.0.1:80",
                "http://127.0.0.1",
                "https://eventpulse.internal:8443" // matches request server scheme/host/port
        );
        for (String path : List.of("/api/auth/refresh", "/api/auth/logout")) {
            for (String fetchSite : List.of("same-origin", "same-site", "none")) {
                for (String origin : trustedOrigins) {
                    cases.add(Arguments.of(
                            "POST " + path + " fetch=" + fetchSite + " trusted=" + origin,
                            "POST", path, fetchSite, origin, null, 200
                    ));
                }
            }
        }

        // 5. Untrusted / malformed Origins blocked on protected POST paths
        List<String> untrustedOrigins = List.of(
                "https://evil.com",
                "http://app.eventpulse.dev",
                "https://app.eventpulse.dev:8443",
                "https://app.eventpulse.dev.evil.com",
                "http://localhost:3000",
                "null",
                "NULL",
                "javascript:alert(1)",
                "not a valid uri"
        );
        for (String path : protectedPaths) {
            for (String origin : untrustedOrigins) {
                cases.add(Arguments.of(
                        "POST " + path + " untrusted origin=" + origin,
                        "POST", path, "same-origin", origin, null, 403
                ));
            }
        }

        // 6. Missing Origin falls back to Referer validation
        for (String path : List.of("/api/auth/refresh", "/api/auth/logout")) {
            cases.add(Arguments.of("POST " + path + " trusted referer", "POST", path, null, null, "https://app.eventpulse.dev/events?page=1", 200));
            cases.add(Arguments.of("POST " + path + " trusted localhost referer", "POST", path, "same-origin", "  ", "http://localhost:5173/bookings", 200));
            cases.add(Arguments.of("POST " + path + " untrusted referer", "POST", path, null, null, "https://attacker.tld/csrf.html", 403));
            cases.add(Arguments.of("POST " + path + " null string referer", "POST", path, null, null, "null", 403));
            cases.add(Arguments.of("POST " + path + " non-http referer", "POST", path, null, null, "file:///etc/passwd", 403));
            cases.add(Arguments.of("POST " + path + " non-browser no origin/referer", "POST", path, null, null, null, 200));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "cookie origin policy: {0}")
    @MethodSource("cookieOriginValidationMatrix")
    void cookieOriginFilterEnforcesCsrfPolicyAcrossMatrix(
            String label,
            String method,
            String path,
            String secFetchSite,
            String origin,
            String referer,
            int expectedStatus
    ) throws Exception {
        CookieOriginValidationFilter filter = new CookieOriginValidationFilter(
                List.of("https://app.eventpulse.dev", "http://localhost:5173", "http://127.0.0.1"),
                OBJECT_MAPPER,
                FIXED_CLOCK
        );

        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setScheme("https");
        request.setServerName("eventpulse.internal");
        request.setServerPort(8443);
        if (secFetchSite != null) {
            request.addHeader("Sec-Fetch-Site", secFetchSite);
        }
        if (origin != null) {
            request.addHeader(HttpHeaders.ORIGIN, origin);
        }
        if (referer != null) {
            request.addHeader(HttpHeaders.REFERER, referer);
        }

        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        if (expectedStatus == 403) {
            assertThat(chain.getRequest()).isNull();
            assertThat(response.getContentAsString()).contains("https://eventpulse.dev/errors/origin-forbidden");
        } else {
            assertThat(chain.getRequest()).isNotNull();
        }
    }

    static Stream<Arguments> originNormalizationCases() {
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of("", null),
                Arguments.of("   ", null),
                Arguments.of("null", null),
                Arguments.of("NULL", null),
                Arguments.of("http://LOCALHOST:80/foo", "http://localhost"),
                Arguments.of("https://EXAMPLE.COM:443/path?x=1", "https://example.com"),
                Arguments.of("https://EXAMPLE.COM:8443/path", "https://example.com:8443"),
                Arguments.of("http://localhost:5173", "http://localhost:5173"),
                Arguments.of("not://valid host", null),
                Arguments.of("/relative/path", null)
        );
    }

    @ParameterizedTest(name = "normalizeOrigin({0}) -> {1}")
    @MethodSource("originNormalizationCases")
    void cookieOriginNormalizerHandlesPortsCasingAndInvalidUris(String raw, String expected) {
        assertThat(CookieOriginValidationFilter.normalizeOrigin(raw)).isEqualTo(expected);
    }

    static Stream<Arguments> userLockoutMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (int maxAttempts : new int[]{3, 5, 8}) {
            for (int attempts = 0; attempts <= maxAttempts + 2; attempts++) {
                boolean expectedLockedAtNow = attempts >= maxAttempts;
                cases.add(Arguments.of(
                        "max=" + maxAttempts + " attempts=" + attempts,
                        maxAttempts,
                        attempts,
                        expectedLockedAtNow
                ));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "user lockout transitions: {0}")
    @MethodSource("userLockoutMatrix")
    void userLockoutStateTransitionsAreExact(
            String label,
            int maxAttempts,
            int attemptsToRecord,
            boolean expectedLocked
    ) {
        User user = new User("  Alice Tester ", "  ALICE@EventPulse.DEV ", "$2a$10$hash", Role.USER);
        assertThat(user.getFullName()).isEqualTo("Alice Tester");
        assertThat(user.getEmail()).isEqualTo("alice@eventpulse.dev");

        OffsetDateTime t0 = OffsetDateTime.parse("2026-12-15T10:00:00Z");
        Duration lockDuration = Duration.ofMinutes(15);

        for (int i = 0; i < attemptsToRecord; i++) {
            user.recordFailedLogin(t0, maxAttempts, lockDuration);
        }

        assertThat(user.getFailedLoginAttempts()).isEqualTo(attemptsToRecord);
        assertThat(user.isLocked(t0)).isEqualTo(expectedLocked);
        if (expectedLocked) {
            assertThat(user.getLockedUntil()).isEqualTo(t0.plus(lockDuration));
            assertThat(user.isLocked(t0.plus(lockDuration).minusNanos(1))).isTrue();
            assertThat(user.isLocked(t0.plus(lockDuration))).isFalse();
        } else {
            assertThat(user.getLockedUntil()).isNull();
        }

        user.resetLoginFailures();
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.isLocked(t0)).isFalse();
    }

    static Stream<Arguments> productionConfigCases() {
        List<Arguments> cases = new ArrayList<>();
        List<String> invalidPasswords = List.of(
                "", "   ", "1234567", "shortpw",
                "eventpulse", "EventPulse", "postgres", "POSTGRES",
                "password", "changeme", "admin", "adminpass123!", "secret",
                "replace_with_prod_pw", "REPLACE-WITH-REAL-PW", "change-this-db-password"
        );
        for (String badPw : invalidPasswords) {
            cases.add(Arguments.of("bad-db-password:" + (badPw.isBlank() ? "<blank>" : badPw), badPw, "false", "https://app.eventpulse.dev", false));
        }

        cases.add(Arguments.of("seed-enabled-true", "Str0ng!ProdDbPassword2026", "true", "https://app.eventpulse.dev", false));
        cases.add(Arguments.of("seed-enabled-TRUE", "Str0ng!ProdDbPassword2026", "TRUE", "https://app.eventpulse.dev", false));

        for (String badCors : List.of("*", "https://ok.dev,*", " * , https://ok.dev ", "https://a.dev,*,https://b.dev")) {
            cases.add(Arguments.of("wildcard-cors:" + badCors, "Str0ng!ProdDbPassword2026", "false", badCors, false));
        }

        for (String goodOrigin : List.of(
                "", "https://app.eventpulse.dev",
                "https://app.eventpulse.dev,https://admin.eventpulse.dev",
                "https://event-pulse.vercel.app"
        )) {
            cases.add(Arguments.of("valid-prod:" + goodOrigin, "Str0ng!ProdDbPassword2026", "false", goodOrigin, true));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "prod config invariant: {0}")
    @MethodSource("productionConfigCases")
    void productionConfigurationValidatorEnforcesFailFastInvariants(
            String label,
            String dbPassword,
            String seedEnabled,
            String corsOrigins,
            boolean shouldPass
    ) {
        MockEnvironment env = prodEnv()
                .withProperty("spring.datasource.password", dbPassword)
                .withProperty("app.seed.enabled", seedEnabled)
                .withProperty("app.cors.allowed-origins", corsOrigins);

        if (shouldPass) {
            assertThatNoException().isThrownBy(() -> ProductionConfigurationValidator.validate(env));
        } else {
            assertThatThrownBy(() -> ProductionConfigurationValidator.validate(env))
                    .isInstanceOf(IllegalStateException.class);
        }
    }
}
