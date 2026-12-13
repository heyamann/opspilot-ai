package com.opspilot.ingestion;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fixed-window-in-a-deque rate limiter keyed by credential id.
 *
 * <p>State is per process. A multi-instance deployment needs a shared counter
 * (for example Redis) - see the documented limitations in the README.</p>
 */
@Component
public class IngestionRateLimiter {

    private final Map<Long, Deque<Long>> windows = new ConcurrentHashMap<>();
    private final int limitPerMinute;

    public IngestionRateLimiter(@Value("${opspilot.ingestion.rate-limit-per-minute:120}") int limitPerMinute) {
        this.limitPerMinute = Math.max(1, limitPerMinute);
    }

    public boolean tryAcquire(Long credentialId) {
        long now = Instant.now().toEpochMilli();
        long windowStart = now - 60_000L;
        Deque<Long> timestamps = windows.computeIfAbsent(credentialId, key -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() < windowStart) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limitPerMinute) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    public int limitPerMinute() {
        return limitPerMinute;
    }
}
