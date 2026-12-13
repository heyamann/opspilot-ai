package com.opspilot.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * API documentation is opt-in. Enabling it in a production profile is treated as
 * a configuration error so a deployment cannot silently expose the specification.
 */
@Component
public class ApiDocsGuard {

    private final boolean enabled;
    private final Environment environment;

    public ApiDocsGuard(
            @Value("${opspilot.api-docs.enabled:false}") boolean enabled,
            Environment environment) {
        this.enabled = enabled;
        this.environment = environment;
    }

    @PostConstruct
    void validate() {
        if (!enabled) {
            return;
        }
        boolean production = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> profile.equalsIgnoreCase("prod") || profile.equalsIgnoreCase("production"));
        if (production) {
            throw new IllegalStateException(
                    "OPSPILOT_API_DOCS_ENABLED must remain false in a production profile. "
                            + "Disable API documentation before starting this deployment.");
        }
    }
}
