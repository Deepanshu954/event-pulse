package com.eventpulse.modules.auth.security;

import com.eventpulse.modules.auth.domain.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class JwtService {

    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_NAME = "name";
    private static final String CLAIM_ROLE = "role";
    private static final List<String> PLACEHOLDER_MARKERS = List.of(
            "change-this",
            "changeme",
            "dev-only",
            "example",
            "replace-with",
            "replace_with",
            "placeholder",
            "insecure",
            "default-secret",
            "test-secret"
    );
    private static final int MIN_PROD_DISTINCT_CHARS = 10;
    private static final double MIN_PROD_SHANNON_ENTROPY = 3.2d;

    private final SecretKey signingKey;
    private final long accessTokenTtlSeconds;
    private final Clock clock;

    @Autowired
    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.access-token-ttl-seconds:900}") long accessTokenTtlSeconds,
            Clock clock,
            Environment environment
    ) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 64) {
            throw new IllegalArgumentException("JWT secret must be at least 64 bytes for HS256 security.");
        }
        if (environment != null && environment.matchesProfiles("prod")) {
            validateProductionSecret(secret);
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtlSeconds = accessTokenTtlSeconds;
        this.clock = clock;
    }

    private static void validateProductionSecret(String secret) {
        String lower = secret.toLowerCase(Locale.ROOT);
        for (String marker : PLACEHOLDER_MARKERS) {
            if (lower.contains(marker)) {
                throw new IllegalStateException("Production JWT secret must not use a placeholder value.");
            }
        }
        long distinctChars = secret.chars().distinct().count();
        if (distinctChars < MIN_PROD_DISTINCT_CHARS || shannonEntropyBitsPerChar(secret) < MIN_PROD_SHANNON_ENTROPY) {
            throw new IllegalStateException(
                    "Production JWT secret has insufficient entropy; provide a cryptographically random 64+ character secret."
            );
        }
    }

    private static double shannonEntropyBitsPerChar(String value) {
        Map<Integer, Integer> frequencies = new HashMap<>();
        value.codePoints().forEach(cp -> frequencies.merge(cp, 1, Integer::sum));
        double length = value.codePointCount(0, value.length());
        double entropy = 0.0d;
        for (int count : frequencies.values()) {
            double probability = count / length;
            entropy -= probability * (Math.log(probability) / Math.log(2.0d));
        }
        return entropy;
    }

    public JwtService(String secret, long accessTokenTtlSeconds, Clock clock) {
        this(secret, accessTokenTtlSeconds, clock, null);
    }

    public String generateAccessToken(UUID userId, String email, String fullName, Role role) {
        Instant now = Instant.now(clock);
        Instant expiry = now.plusSeconds(accessTokenTtlSeconds);

        return Jwts.builder()
                .subject(userId.toString())
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_NAME, fullName)
                .claim(CLAIM_ROLE, role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public Optional<AuthenticatedUser> parseAndValidate(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .clock(() -> Date.from(Instant.now(clock)))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String subject = claims.getSubject();
            String email = claims.get(CLAIM_EMAIL, String.class);
            String fullName = claims.get(CLAIM_NAME, String.class);
            String roleName = claims.get(CLAIM_ROLE, String.class);
            if (subject == null || email == null || fullName == null || roleName == null) {
                return Optional.empty();
            }

            UUID userId = UUID.fromString(subject);
            Role role = Role.valueOf(roleName);

            return Optional.of(new AuthenticatedUser(userId, email, fullName, role));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public long getAccessTokenTtlSeconds() {
        return accessTokenTtlSeconds;
    }
}
