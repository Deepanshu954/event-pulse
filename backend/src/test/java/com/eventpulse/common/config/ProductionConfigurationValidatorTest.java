package com.eventpulse.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionConfigurationValidatorTest {

    @Test
    void rejectsWeakOrMissingProdDatabasePassword() {
        MockEnvironment blankEnv = new MockEnvironment()
                .withProperty("spring.datasource.password", "")
                .withProperty("app.seed.enabled", "false")
                .withProperty("app.cors.allowed-origins", "https://eventpulse.app");

        assertThatThrownBy(() -> ProductionConfigurationValidator.validate(blankEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("database password");

        MockEnvironment placeholderEnv = new MockEnvironment()
                .withProperty("spring.datasource.password", "replace_with_strong_db_password")
                .withProperty("app.seed.enabled", "false")
                .withProperty("app.cors.allowed-origins", "https://eventpulse.app");

        assertThatThrownBy(() -> ProductionConfigurationValidator.validate(placeholderEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("database password");
    }

    @Test
    void rejectsDemoSeedingAndWildcardCorsInProd() {
        MockEnvironment seededEnv = new MockEnvironment()
                .withProperty("spring.datasource.password", "N9!xQ7vL#2mP8zR4tW")
                .withProperty("app.seed.enabled", "true")
                .withProperty("app.cors.allowed-origins", "https://eventpulse.app");

        assertThatThrownBy(() -> ProductionConfigurationValidator.validate(seededEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seeding");

        MockEnvironment wildcardCorsEnv = new MockEnvironment()
                .withProperty("spring.datasource.password", "N9!xQ7vL#2mP8zR4tW")
                .withProperty("app.seed.enabled", "false")
                .withProperty("app.cors.allowed-origins", "*");

        assertThatThrownBy(() -> ProductionConfigurationValidator.validate(wildcardCorsEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Wildcard CORS");
    }

    @Test
    void acceptsHardenedProdConfiguration() {
        MockEnvironment validEnv = new MockEnvironment()
                .withProperty("spring.datasource.password", "N9!xQ7vL#2mP8zR4tW")
                .withProperty("app.seed.enabled", "false")
                .withProperty("app.cors.allowed-origins", "https://eventpulse.app");

        assertThatCode(() -> ProductionConfigurationValidator.validate(validEnv))
                .doesNotThrowAnyException();
    }
}
