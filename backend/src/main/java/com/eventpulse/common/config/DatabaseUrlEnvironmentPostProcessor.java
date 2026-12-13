package com.eventpulse.common.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Normalizes cloud Postgres connection strings (such as Neon/Vercel DATABASE_URL or POSTGRES_URL)
 * into Spring JDBC DataSource and Flyway properties when explicit POSTGRES_HOST config is absent.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY_SOURCE_NAME = "eventpulse-cloud-database-url";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String postgresHost = environment.getProperty("POSTGRES_HOST");
        String explicitJdbcUrl = environment.getProperty("SPRING_DATASOURCE_URL");
        if ((postgresHost != null && !postgresHost.isBlank())
                || (explicitJdbcUrl != null && !explicitJdbcUrl.isBlank())) {
            return;
        }

        String primaryUrl = firstNonBlank(
                environment.getProperty("DATABASE_URL"),
                environment.getProperty("POSTGRES_URL")
        );
        if (primaryUrl == null) {
            return;
        }

        Map<String, Object> overrides = new LinkedHashMap<>();
        ParsedJdbcTarget primary = parsePostgresUrl(primaryUrl);
        overrides.put("spring.datasource.url", primary.jdbcUrl());
        if (primary.username() != null) {
            overrides.put("spring.datasource.username", primary.username());
        }
        if (primary.password() != null) {
            overrides.put("spring.datasource.password", primary.password());
        }

        String directUrl = firstNonBlank(
                environment.getProperty("DATABASE_URL_UNPOOLED"),
                environment.getProperty("POSTGRES_URL_NON_POOLING")
        );
        if (directUrl != null && !directUrl.equals(primaryUrl)) {
            ParsedJdbcTarget direct = parsePostgresUrl(directUrl);
            overrides.put("spring.flyway.url", direct.jdbcUrl());
            if (direct.username() != null) {
                overrides.put("spring.flyway.user", direct.username());
            }
            if (direct.password() != null) {
                overrides.put("spring.flyway.password", direct.password());
            }
        }

        environment.getPropertySources().addFirst(new MapPropertySource(PROPERTY_SOURCE_NAME, overrides));
    }

    static ParsedJdbcTarget parsePostgresUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("jdbc:postgresql://")) {
            return new ParsedJdbcTarget(trimmed, null, null);
        }

        String normalizedScheme = trimmed
                .replaceFirst("^postgres://", "postgresql://");
        if (!normalizedScheme.startsWith("postgresql://")) {
            throw new IllegalArgumentException("Unsupported database URL scheme.");
        }

        URI uri = URI.create(normalizedScheme);
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Database URL must include a valid hostname.");
        }

        StringBuilder jdbc = new StringBuilder("jdbc:postgresql://").append(host);
        if (uri.getPort() != -1) {
            jdbc.append(':').append(uri.getPort());
        }
        String path = uri.getRawPath();
        jdbc.append(path != null && !path.isBlank() ? path : "/");
        if (uri.getRawQuery() != null && !uri.getRawQuery().isBlank()) {
            jdbc.append('?').append(uri.getRawQuery());
        }

        String username = null;
        String password = null;
        String rawUserInfo = uri.getRawUserInfo();
        if (rawUserInfo != null && !rawUserInfo.isBlank()) {
            String[] parts = rawUserInfo.split(":", 2);
            username = decode(parts[0]);
            if (parts.length == 2) {
                password = decode(parts[1]);
            }
        }

        return new ParsedJdbcTarget(jdbc.toString(), username, password);
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate;
            }
        }
        return null;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    record ParsedJdbcTarget(String jdbcUrl, String username, String password) {
    }
}
