package com.opspilot.investigation;

import com.opspilot.domain.ApplicationLog;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

public final class LogSignals {

    private LogSignals() {
    }

    public static String messageOf(ApplicationLog log) {
        return log.getMessage() == null ? "" : log.getMessage().toLowerCase(Locale.ROOT);
    }

    public static boolean messageContainsAny(ApplicationLog log, String... tokens) {
        String message = messageOf(log);
        return Arrays.stream(tokens).anyMatch(message::contains);
    }

    public static boolean eventTypeEquals(ApplicationLog log, String eventType) {
        return log.getEventType() != null && log.getEventType().equalsIgnoreCase(eventType);
    }

    public static List<ApplicationLog> matching(List<ApplicationLog> logs, Predicate<ApplicationLog> predicate) {
        return logs.stream().filter(predicate).toList();
    }

    public static long countHttpStatuses(List<ApplicationLog> logs, int minimum) {
        return logs.stream()
                .filter(log -> log.getHttpStatus() != null && log.getHttpStatus() >= minimum)
                .count();
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
