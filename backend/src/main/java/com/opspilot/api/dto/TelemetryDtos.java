package com.opspilot.api.dto;

import com.opspilot.domain.MetricSample;
import com.opspilot.domain.TelemetryEvent;
import com.opspilot.domain.enums.LogSeverity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class TelemetryDtos {

    private TelemetryDtos() {
    }

    public record LogRecord(
            @NotNull Instant timestamp,
            @NotBlank @Size(max = 2000) String message,
            @Size(max = 10) String level,
            @Size(max = 160) String logger,
            @Size(max = 64) String traceId,
            @Size(max = 32) String spanId,
            @Size(max = 200) String exceptionClass,
            @Size(max = 2000) String exceptionMessage,
            Integer httpStatus,
            Integer latencyMs,
            @Size(max = 80) String eventType,
            @Size(max = 80) String requestId,
            @Size(max = 60) String errorCode,
            @Size(max = 20) String environment,
            Map<String, Object> attributes) {
    }

    public record LogBatch(
            @Size(max = 200) List<@Valid LogRecord> records,
            @Size(max = 20) String environment) {
    }

    public record EventRecord(
            @NotNull Instant timestamp,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 60) String eventType,
            @Size(max = 10) String severity,
            @Size(max = 2000) String message,
            @Size(max = 64) String traceId,
            @Size(max = 32) String spanId,
            Integer durationMs,
            Integer httpStatus,
            @Size(max = 200) String exceptionClass,
            @Size(max = 120) String dedupeKey,
            @Size(max = 20) String environment,
            Map<String, Object> attributes) {
    }

    public record EventBatch(
            @Size(max = 200) List<@Valid EventRecord> events,
            @Size(max = 20) String environment) {
    }

    public record MetricRecord(
            @NotNull Instant timestamp,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 20) String type,
            @NotNull @DecimalMin("0.0") @DecimalMax("1000000000000.0") Double value,
            @Size(max = 40) String unit,
            Map<String, Object> attributes) {
    }

    public record MetricBatch(
            @Size(max = 200) List<@Valid MetricRecord> metrics,
            @Size(max = 20) String environment) {
    }

    public record IngestionResponse(
            int accepted,
            int rejected,
            int duplicates,
            List<String> warnings,
            Long incidentId,
            String incidentReference,
            String service) {
    }

    public record TelemetryEventView(
            Long id,
            Long serviceId,
            String serviceName,
            String eventType,
            LogSeverity severity,
            String name,
            String message,
            String traceId,
            String spanId,
            Integer durationMs,
            Integer httpStatus,
            String exceptionClass,
            String environment,
            Instant occurredAt,
            Long incidentId,
            String incidentReference,
            String attributes) {

        public static TelemetryEventView from(TelemetryEvent event) {
            return new TelemetryEventView(
                    event.getId(),
                    event.getService().getId(),
                    event.getService().getName(),
                    event.getEventType(),
                    event.getSeverity(),
                    event.getName(),
                    event.getMessage(),
                    event.getTraceId(),
                    event.getSpanId(),
                    event.getDurationMs(),
                    event.getHttpStatus(),
                    event.getExceptionClass(),
                    event.getEnvironment(),
                    event.getOccurredAt(),
                    event.getIncident() == null ? null : event.getIncident().getId(),
                    event.getIncident() == null ? null : event.getIncident().getReference(),
                    event.getAttributes());
        }
    }

    public record MetricSampleView(
            Long id,
            Long serviceId,
            String serviceName,
            String metricName,
            String metricType,
            double value,
            String unit,
            Instant occurredAt,
            String attributes) {

        public static MetricSampleView from(MetricSample sample) {
            return new MetricSampleView(
                    sample.getId(),
                    sample.getService().getId(),
                    sample.getService().getName(),
                    sample.getMetricName(),
                    sample.getMetricType(),
                    sample.getValue(),
                    sample.getUnit(),
                    sample.getOccurredAt(),
                    sample.getAttributes());
        }
    }

    public record RecentTelemetry(
            List<TelemetryEventView> events,
            List<MetricSampleView> metrics) {
    }

    public record AcknowledgeRequest(String note) {
    }

    public record AttributesPayload(Map<String, Object> attributes) {
    }
}
