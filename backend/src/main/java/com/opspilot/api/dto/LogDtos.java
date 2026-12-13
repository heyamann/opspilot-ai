package com.opspilot.api.dto;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.enums.LogSeverity;

import java.time.Instant;

public final class LogDtos {

    private LogDtos() {
    }

    public record LogEntry(
            Long id,
            Long serviceId,
            String serviceName,
            Long incidentId,
            String incidentReference,
            Instant occurredAt,
            LogSeverity severity,
            String message,
            String eventType,
            Integer httpStatus,
            Integer latencyMs,
            String requestId,
            String logger,
            String errorCode,
            String traceId,
            String spanId,
            String environment,
            String exceptionClass,
            String exceptionMessage,
            String attributes) {

        public static LogEntry from(ApplicationLog log) {
            return new LogEntry(
                    log.getId(),
                    log.getService().getId(),
                    log.getService().getName(),
                    log.getIncident() == null ? null : log.getIncident().getId(),
                    log.getIncident() == null ? null : log.getIncident().getReference(),
                    log.getOccurredAt(),
                    log.getSeverity(),
                    log.getMessage(),
                    log.getEventType(),
                    log.getHttpStatus(),
                    log.getLatencyMs(),
                    log.getRequestId(),
                    log.getLogger(),
                    log.getErrorCode(),
                    log.getTraceId(),
                    log.getSpanId(),
                    log.getEnvironment(),
                    log.getExceptionClass(),
                    log.getExceptionMessage(),
                    log.getAttributes());
        }
    }
}
