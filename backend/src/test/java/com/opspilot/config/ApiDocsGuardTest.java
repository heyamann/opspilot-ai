package com.opspilot.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiDocsGuardTest {

    @Test
    void disabledDocsNeedNoFurtherChecks() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatCode(() -> new ApiDocsGuard(false, environment).validate())
                .doesNotThrowAnyException();
    }

    @Test
    void enabledDocsAreAllowedOutsideProduction() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");

        assertThatCode(() -> new ApiDocsGuard(true, environment).validate())
                .doesNotThrowAnyException();
    }

    @Test
    void enabledDocsFailFastInProduction() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatThrownBy(() -> new ApiDocsGuard(true, environment).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("production");
    }
}
