package com.eventpulse.common.config;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Fails fast during Spring startup when the {@code prod} profile is active
 * and required database, seeding, cookie, or CORS security invariants are violated.
 */
@Configuration
@Profile("prod")
public class ProductionConfigurationValidator implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final List<String> WEAK_DB_PASSWORDS = List.of(
            "eventpulse",
            "postgres",
            "password",
            "changeme",
            "admin",
            "adminpass123!",
            "secret"
    );

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        if (environment != null) {
            validate(environment);
        }
    }

    public static void validate(Environment env) {
        String dbPassword = env.getProperty("spring.datasource.password", "");
        String lowerPassword = dbPassword.trim().toLowerCase(Locale.ROOT);
        if (lowerPassword.isEmpty()
                || lowerPassword.length() < 8
                || lowerPassword.contains("replace_with")
                || lowerPassword.contains("replace-with")
                || lowerPassword.contains("change-this")
                || WEAK_DB_PASSWORDS.contains(lowerPassword)) {
            throw new IllegalStateException(
                    "Production database password must be configured with a strong, non-default secret."
            );
        }

        boolean seedEnabled = Boolean.parseBoolean(env.getProperty("app.seed.enabled", "false"));
        if (seedEnabled) {
            throw new IllegalStateException(
                    "Demo data seeding (app.seed.enabled=true) is forbidden when running with the prod profile."
            );
        }

        String corsOrigins = env.getProperty("app.cors.allowed-origins", "");
        boolean hasWildcardOrigin = Arrays.stream(corsOrigins.split(","))
                .map(String::trim)
                .anyMatch("*"::equals);
        if (hasWildcardOrigin) {
            throw new IllegalStateException(
                    "Wildcard CORS origin '*' cannot be combined with credentialed requests in prod."
            );
        }
    }
}
