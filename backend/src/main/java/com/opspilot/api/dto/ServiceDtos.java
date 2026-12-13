package com.opspilot.api.dto;

import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.enums.DependencyType;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.ServiceEnvironment;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ServiceDtos {

    private ServiceDtos() {
    }

    public record ServiceSummary(
            Long id,
            Long organizationId,
            String name,
            String description,
            ServiceEnvironment environment,
            String owningTeam,
            HealthStatus healthStatus,
            Instant lastHealthCheckAt,
            Instant lastTelemetryAt,
            String connectionStatus,
            boolean archived,
            long activeIncidents,
            Instant createdAt,
            Instant updatedAt) {

        public static ServiceSummary from(MonitoredService service, long activeIncidents) {
            return from(service, activeIncidents, service.getLastTelemetryAt() == null ? "NO_TELEMETRY" : "CONNECTED");
        }

        public static ServiceSummary from(
                MonitoredService service, long activeIncidents, String connectionStatus) {
            return new ServiceSummary(
                    service.getId(),
                    service.getOrganizationId(),
                    service.getName(),
                    service.getDescription(),
                    service.getEnvironment(),
                    service.getOwningTeam(),
                    service.getHealthStatus(),
                    service.getLastHealthCheckAt(),
                    service.getLastTelemetryAt(),
                    connectionStatus,
                    service.isArchived(),
                    activeIncidents,
                    service.getCreatedAt(),
                    service.getUpdatedAt());
        }
    }

    public record DependencyView(
            Long serviceId,
            String name,
            HealthStatus healthStatus,
            DependencyType dependencyType) {
    }

    public record ServiceDetail(
            ServiceSummary service,
            List<DependencyView> dependencies,
            List<IncidentDtos.IncidentSummary> recentIncidents,
            List<LogDtos.LogEntry> recentLogs,
            long totalIncidents,
            long resolvedIncidents) {
    }

    public record ServiceRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 1000) String description,
            @NotNull ServiceEnvironment environment,
            @NotBlank @Size(max = 120) String owningTeam,
            HealthStatus healthStatus,
            List<Long> dependencyIds) {
    }

    public record HealthCheckResponse(
            Long serviceId,
            HealthStatus previousStatus,
            HealthStatus currentStatus,
            String rationale,
            Instant checkedAt,
            long errorCount24h,
            long totalCount24h) {
    }

    public record HealthPoint(Instant occurredAt, double value) {
    }

    public record HealthSeries(String metricName, String unit, List<HealthPoint> points) {
    }

    /**
     * Stored metric samples for one service over a bounded window, grouped by
     * metric name so a dashboard can chart each series without extra calls.
     */
    public record HealthHistory(
            Long serviceId,
            String serviceName,
            HealthStatus healthStatus,
            Instant from,
            Instant to,
            int windowHours,
            int sampleCount,
            int syntheticSampleCount,
            List<HealthSeries> series) {
    }

    public record CredentialView(
            Long id,
            String name,
            String tokenPrefix,
            Instant createdAt,
            Instant lastUsedAt,
            Instant revokedAt,
            boolean active) {
    }

    /**
     * Returned only at creation time: the raw token is never persisted in a
     * recoverable form and cannot be shown again.
     */
    public record CredentialCreated(
            Long id,
            String name,
            String tokenPrefix,
            String token,
            Instant createdAt,
            String warning) {
    }

    public record CreateCredentialRequest(
            @Size(max = 120) String name) {
    }

    public record IntegrationView(
            ServiceSummary service,
            List<CredentialView> credentials,
            Instant lastTelemetryAt,
            long telemetryEvents24h,
            long metricSamples24h,
            String connectionStatus,
            String connectionDetail,
            Instant lastIngestionErrorAt,
            String lastIngestionError,
            boolean ingestionEnabled,
            String ingestionEndpoint,
            List<String> quickstart) {
    }
}
