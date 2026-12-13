package com.opspilot.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayDemoDataConfigTest {

    private static final List<String> LOCATIONS =
            List.of("classpath:db/migration", "classpath:db/demo");

    @Test
    void keepsDemoLocationWhenSeedingIsEnabled() {
        assertThat(FlywayDemoDataConfig.effectiveLocations(LOCATIONS, true))
                .containsExactly("classpath:db/migration", "classpath:db/demo");
    }

    @Test
    void removesDemoLocationWhenSeedingIsDisabled() {
        assertThat(FlywayDemoDataConfig.effectiveLocations(LOCATIONS, false))
                .containsExactly("classpath:db/migration");
    }
}
