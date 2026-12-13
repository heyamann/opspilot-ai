package com.opspilot.api.dto;

import java.time.Instant;
import java.util.List;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record Summary(
            long totalServices,
            long healthyServices,
            long degradedServices,
            long downServices,
            long activeIncidents,
            long criticalIncidents,
            long resolvedIncidents,
            Double averageResolutionMinutes,
            long pendingApprovals,
            long servicesWithTelemetry,
            long telemetryEvents24h,
            long metricSamples24h,
            Instant lastTelemetryAt,
            List<IncidentDtos.IncidentSummary> recentIncidents,
            List<TelemetryDtos.TelemetryEventView> recentTelemetry,
            List<AuditDtos.AuditEntry> recentActivity) {
    }

    public record HealthSlice(String status, long count) {
    }

    public record SeveritySlice(String severity, long count) {
    }

    public record TrendPoint(String date, long created, long resolved) {
    }

    public record Metrics(
            List<HealthSlice> healthDistribution,
            List<SeveritySlice> severityBreakdown,
            List<TrendPoint> incidentTrend,
            Double averageResolutionMinutes,
            long investigationsLast7Days) {
    }
}
