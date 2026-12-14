package com.eventpulse.common.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("DatabaseUrlEnvironmentPostProcessor Parsing & Env Matrix")
class DatabaseUrlEnvironmentPostProcessorMatrixTest {

    static Stream<Arguments> validPostgresUrlCases() {
        List<Arguments> cases = new ArrayList<>();
        for (String scheme : List.of("postgres://", "postgresql://")) {
            cases.add(Arguments.of(
                    scheme + "basic",
                    scheme + "epuser:eppass@db.example.com:5432/eventpulse",
                    "jdbc:postgresql://db.example.com:5432/eventpulse",
                    "epuser",
                    "eppass"
            ));
            cases.add(Arguments.of(
                    scheme + "no-port-with-ssl-query",
                    scheme + "neon_owner:secret%402026@ep-cool-pooler.us-east-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require",
                    "jdbc:postgresql://ep-cool-pooler.us-east-1.aws.neon.tech/neondb?sslmode=require&channel_binding=require",
                    "neon_owner",
                    "secret@2026"
            ));
            cases.add(Arguments.of(
                    scheme + "percent-encoded-specials",
                    scheme + "user%2Fname:p%23ss%3A%2Fword%25@pg.internal:6432/appdb?connectTimeout=5",
                    "jdbc:postgresql://pg.internal:6432/appdb?connectTimeout=5",
                    "user/name",
                    "p#ss:/word%"
            ));
            cases.add(Arguments.of(
                    scheme + "no-userinfo",
                    "  " + scheme + "localhost:5433/testdb  ",
                    "jdbc:postgresql://localhost:5433/testdb",
                    null,
                    null
            ));
        }
        cases.add(Arguments.of(
                "already-jdbc",
                "jdbc:postgresql://localhost:5432/eventpulse?sslmode=disable",
                "jdbc:postgresql://localhost:5432/eventpulse?sslmode=disable",
                null,
                null
        ));
        return cases.stream();
    }

    @ParameterizedTest(name = "valid Postgres URL parsed: {0}")
    @MethodSource("validPostgresUrlCases")
    void parsesCloudAndJdbcPostgresUrlsCleanly(
            String label,
            String rawUrl,
            String expectedJdbc,
            String expectedUser,
            String expectedPassword
    ) {
        DatabaseUrlEnvironmentPostProcessor.ParsedJdbcTarget parsed =
                DatabaseUrlEnvironmentPostProcessor.parsePostgresUrl(rawUrl);

        assertThat(parsed.jdbcUrl()).isEqualTo(expectedJdbc);
        assertThat(parsed.username()).isEqualTo(expectedUser);
        assertThat(parsed.password()).isEqualTo(expectedPassword);
    }

    static Stream<Arguments> invalidPostgresUrlCases() {
        return Stream.of(
                Arguments.of("mysql-scheme", "mysql://user:pw@localhost:3306/db"),
                Arguments.of("http-scheme", "https://localhost:5432/db"),
                Arguments.of("empty-string", ""),
                Arguments.of("missing-host", "postgresql:///onlypath"),
                Arguments.of("bare-hostname", "localhost:5432/db")
        );
    }

    @ParameterizedTest(name = "invalid DB URL rejected: {0}")
    @MethodSource("invalidPostgresUrlCases")
    void rejectsUnsupportedSchemesAndMissingHosts(String label, String badUrl) {
        assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.parsePostgresUrl(badUrl))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> envOverridePrecedenceCases() {
        return Stream.of(
                Arguments.of(
                        "explicit-spring-url-wins",
                        "jdbc:postgresql://explicit:5432/db",
                        "postgresql://ignored:pw@other/db",
                        null,
                        "jdbc:postgresql://explicit:5432/db",
                        null
                ),
                Arguments.of(
                        "database-url-and-unpooled-flyway",
                        null,
                        "postgres://pooler:pw1@pool.neon.tech/app?sslmode=require",
                        "postgres://direct:pw2@direct.neon.tech/app?sslmode=require",
                        "jdbc:postgresql://pool.neon.tech/app?sslmode=require",
                        "jdbc:postgresql://direct.neon.tech/app?sslmode=require"
                ),
                Arguments.of(
                        "same-unpooled-skips-duplicate-flyway",
                        null,
                        "postgresql://u:p@host.neon.tech/app",
                        "postgresql://u:p@host.neon.tech/app",
                        "jdbc:postgresql://host.neon.tech/app",
                        null
                )
        );
    }

    @ParameterizedTest(name = "env post-processor precedence: {0}")
    @MethodSource("envOverridePrecedenceCases")
    void postProcessEnvironmentAppliesExpectedPrecedence(
            String label,
            String explicitJdbc,
            String databaseUrl,
            String unpooledUrl,
            String expectedSpringUrl,
            String expectedFlywayUrl
    ) {
        MockEnvironment env = new MockEnvironment();
        if (explicitJdbc != null) {
            env.setProperty("SPRING_DATASOURCE_URL", explicitJdbc);
            env.setProperty("spring.datasource.url", explicitJdbc);
        }
        if (databaseUrl != null) {
            env.setProperty("DATABASE_URL", databaseUrl);
        }
        if (unpooledUrl != null) {
            env.setProperty("DATABASE_URL_UNPOOLED", unpooledUrl);
        }

        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("spring.datasource.url")).isEqualTo(expectedSpringUrl);
        assertThat(env.getProperty("spring.flyway.url")).isEqualTo(expectedFlywayUrl);
    }
}
