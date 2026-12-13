package com.opspilot.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-instance login throttling. A distributed deployment should move this state
 * to a shared store (for example Redis) so all instances share the counters.
 */
@Component
public class LoginAttemptService {

    private final int maxAttempts;
    private final Duration lockDuration;
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    public LoginAttemptService(
            @Value("${opspilot.security.login.max-attempts}") int maxAttempts,
            @Value("${opspilot.security.login.lock-minutes}") long lockMinutes) {
        this.maxAttempts = maxAttempts;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
    }

    public boolean isLocked(String key) {
        Attempt attempt = attempts.get(key);
        if (attempt == null || attempt.lockedUntil == null) {
            return false;
        }
        if (attempt.lockedUntil.isAfter(Instant.now())) {
            return true;
        }
        attempts.remove(key);
        return false;
    }

    public void recordFailure(String key) {
        attempts.compute(key, (ignored, existing) -> {
            Attempt current = existing == null ? new Attempt(0, null) : existing;
            int failures = current.failures + 1;
            Instant lockedUntil = failures >= maxAttempts ? Instant.now().plus(lockDuration) : null;
            return new Attempt(lockedUntil == null ? failures : 0, lockedUntil);
        });
    }

    public void reset(String key) {
        attempts.remove(key);
    }

    public long remainingLockSeconds(String key) {
        Attempt attempt = attempts.get(key);
        if (attempt == null || attempt.lockedUntil == null) {
            return 0;
        }
        long seconds = Duration.between(Instant.now(), attempt.lockedUntil).toSeconds();
        return Math.max(seconds, 0);
    }

    private record Attempt(int failures, Instant lockedUntil) {
    }
}
