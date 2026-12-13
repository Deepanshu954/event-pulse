package com.eventpulse.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseUrlEnvironmentPostProcessorTest {

    private final DatabaseUrlEnvironmentPostProcessor processor = new DatabaseUrlEnvironmentPostProcessor();

    @Test
    void convertsCloudPostgresUrlsEvenWhenNeonAlsoSetsPostgresHost() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("POSTGRES_HOST", "ep-pooler.us-east-1.aws.neon.tech")
                .withProperty("DATABASE_URL", "postgres://app_user:sec%21ret@ep-pooler.us-east-1.aws.neon.tech:5432/neondb?sslmode=require")
                .withProperty("DATABASE_URL_UNPOOLED", "postgresql://app_user:sec%21ret@ep-direct.us-east-1.aws.neon.tech/neondb?sslmode=require");

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://ep-pooler.us-east-1.aws.neon.tech:5432/neondb?sslmode=require");
        assertThat(env.getProperty("spring.datasource.username")).isEqualTo("app_user");
        assertThat(env.getProperty("spring.datasource.password")).isEqualTo("sec!ret");

        assertThat(env.getProperty("spring.flyway.url"))
                .isEqualTo("jdbc:postgresql://ep-direct.us-east-1.aws.neon.tech/neondb?sslmode=require");
        assertThat(env.getProperty("spring.flyway.user")).isEqualTo("app_user");
        assertThat(env.getProperty("spring.flyway.password")).isEqualTo("sec!ret");
    }

    @Test
    void skipsOverrideWhenExplicitJdbcUrlIsProvided() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("SPRING_DATASOURCE_URL", "jdbc:postgresql://postgres:5432/event_pulse")
                .withProperty("DATABASE_URL", "postgres://ignored:ignored@ignored/db");

        processor.postProcessEnvironment(env, new SpringApplication());

        assertThat(env.getPropertySources().contains(DatabaseUrlEnvironmentPostProcessor.PROPERTY_SOURCE_NAME)).isFalse();
    }

    @Test
    void rejectsUnsupportedUrlScheme() {
        assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.parsePostgresUrl("mysql://user:pass@host/db"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported");
    }
}
