package com.opspilot.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoginAttemptServiceTest {

    @Test
    void locksAfterTheConfiguredNumberOfFailures() {
        LoginAttemptService service = new LoginAttemptService(3, 15);
        String key = "viewer@opspilot.dev|127.0.0.1";

        service.recordFailure(key);
        service.recordFailure(key);
        assertThat(service.isLocked(key)).isFalse();

        service.recordFailure(key);
        assertThat(service.isLocked(key)).isTrue();
        assertThat(service.remainingLockSeconds(key)).isGreaterThan(0);
    }

    @Test
    void resetClearsTheCounter() {
        LoginAttemptService service = new LoginAttemptService(1, 15);
        String key = "viewer@opspilot.dev|127.0.0.1";

        service.recordFailure(key);
        assertThat(service.isLocked(key)).isTrue();

        service.reset(key);
        assertThat(service.isLocked(key)).isFalse();
    }
}
