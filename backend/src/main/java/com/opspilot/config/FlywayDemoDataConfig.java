package com.opspilot.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayConfigurationCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.flyway.FlywayProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * The demo seed is a Flyway location, so the `opspilot.seed.demo-data` flag must
 * remove that location before Flyway validates and migrates. Without this,
 * setting OPSPILOT_SEED_DEMO_DATA=false on a fresh non-production database
 * would still create the demonstration accounts.
 */
@Configuration(proxyBeanMethods = false)
public class FlywayDemoDataConfig {

    @Bean
    @ConditionalOnProperty(prefix = "spring.flyway", name = "enabled", havingValue = "true", matchIfMissing = true)
    FlywayConfigurationCustomizer demoSeedLocations(
            FlywayProperties flywayProperties,
            @Value("${opspilot.seed.demo-data:false}") boolean seedDemoData) {
        return configuration -> {
            if (!seedDemoData) {
                configuration.locations(effectiveLocations(flywayProperties.getLocations(), false));
            }
        };
    }

    static String[] effectiveLocations(List<String> configuredLocations, boolean seedDemoData) {
        if (seedDemoData) {
            return configuredLocations.toArray(String[]::new);
        }
        return configuredLocations.stream()
                .filter(location -> !location.contains("db/demo"))
                .toArray(String[]::new);
    }
}
