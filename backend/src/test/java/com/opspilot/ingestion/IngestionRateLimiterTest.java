package com.opspilot.ingestion;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IngestionRateLimiterTest {

    @Test
    void allowsExactlyTheConfiguredBudgetPerCredential() {
        IngestionRateLimiter limiter = new IngestionRateLimiter(3);

        assertThat(limiter.limitPerMinute()).isEqualTo(3);
        assertThat(limiter.tryAcquire(1L)).isTrue();
        assertThat(limiter.tryAcquire(1L)).isTrue();
        assertThat(limiter.tryAcquire(1L)).isTrue();
        assertThat(limiter.tryAcquire(1L)).isFalse();
    }

    @Test
    void credentialsHaveIndependentBudgets() {
        IngestionRateLimiter limiter = new IngestionRateLimiter(2);

        assertThat(limiter.tryAcquire(10L)).isTrue();
        assertThat(limiter.tryAcquire(10L)).isTrue();
        assertThat(limiter.tryAcquire(10L)).isFalse();

        // Exhausting one credential must not rate-limit another service.
        assertThat(limiter.tryAcquire(20L)).isTrue();
        assertThat(limiter.tryAcquire(20L)).isTrue();
        assertThat(limiter.tryAcquire(20L)).isFalse();
    }

    @Test
    void rejectsNonPositiveLimitsByFallingBackToOneRequestPerMinute() {
        IngestionRateLimiter limiter = new IngestionRateLimiter(0);

        assertThat(limiter.limitPerMinute()).isEqualTo(1);
        assertThat(limiter.tryAcquire(5L)).isTrue();
        assertThat(limiter.tryAcquire(5L)).isFalse();
    }
}
