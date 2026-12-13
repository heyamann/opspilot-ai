package com.opspilot.ingestion;

import com.opspilot.domain.enums.LogSeverity;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Removes credential-bearing attribute keys before anything is persisted.
 * Telemetry must never become a side channel for secrets.
 */
@Component
public class TelemetrySanitizer {

    private static final Set<String> BLOCKED_KEY_FRAGMENTS = Set.of(
            "password", "passwd", "secret", "token", "authorization", "apikey", "api_key",
            "cookie", "credential", "jwt", "sessionid", "session_id", "private_key", "client_secret");

    public boolean isBlockedKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("-", "_");
        return BLOCKED_KEY_FRAGMENTS.stream().anyMatch(normalized::contains);
    }

    public Map<String, Object> sanitize(Map<String, Object> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> clean = new LinkedHashMap<>();
        attributes.forEach((key, value) -> {
            if (!isBlockedKey(key) && value != null) {
                clean.put(key, value);
            }
        });
        return clean;
    }

    public String severityOrDefault(String level, LogSeverity fallback) {
        if (level == null || level.isBlank()) {
            return fallback.name();
        }
        String normalized = level.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "TRACE", "DEBUG" -> LogSeverity.DEBUG.name();
            case "INFO" -> LogSeverity.INFO.name();
            case "WARN", "WARNING" -> LogSeverity.WARN.name();
            case "ERROR", "SEVERE" -> LogSeverity.ERROR.name();
            case "FATAL", "CRITICAL" -> LogSeverity.FATAL.name();
            default -> fallback.name();
        };
    }
}
