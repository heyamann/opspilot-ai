package com.opspilot.service;

import com.opspilot.api.dto.AuditDtos;
import com.opspilot.api.dto.DashboardDtos;
import com.opspilot.api.dto.IncidentDtos;
import com.opspilot.api.dto.TelemetryDtos;
import com.opspilot.domain.Incident;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.repository.ApprovalRequestRepository;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.InvestigationRepository;
import com.opspilot.repository.MetricSampleRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.repository.TelemetryEventRepository;
import com.opspilot.security.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

@Service
public class DashboardService {

    private static final Set<IncidentStatus> ACTIVE_STATUSES =
            EnumSet.of(IncidentStatus.OPEN, IncidentStatus.INVESTIGATING, IncidentStatus.MITIGATING);

    private final ServiceRepository serviceRepository;
    private final IncidentRepository incidentRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final InvestigationRepository investigationRepository;
    private final ApplicationLogRepository logRepository;
    private final TelemetryEventRepository telemetryEventRepository;
    private final MetricSampleRepository metricRepository;
    private final AuditService auditService;
    private final TenantContext tenantContext;

    public DashboardService(
            ServiceRepository serviceRepository,
            IncidentRepository incidentRepository,
            ApprovalRequestRepository approvalRepository,
            InvestigationRepository investigationRepository,
            ApplicationLogRepository logRepository,
            TelemetryEventRepository telemetryEventRepository,
            MetricSampleRepository metricRepository,
            AuditService auditService,
            TenantContext tenantContext) {
        this.serviceRepository = serviceRepository;
        this.incidentRepository = incidentRepository;
        this.approvalRepository = approvalRepository;
        this.investigationRepository = investigationRepository;
        this.logRepository = logRepository;
        this.telemetryEventRepository = telemetryEventRepository;
        this.metricRepository = metricRepository;
        this.auditService = auditService;
        this.tenantContext = tenantContext;
    }

    @Transactional(readOnly = true)
    public DashboardDtos.Summary summary() {
        Long organizationId = tenantContext.requireOrganizationId();
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);

        List<MonitoredService> services = serviceRepository
                .findByOrganization_IdAndArchivedFalseOrderByNameAsc(organizationId);
        Instant lastTelemetryAt = services.stream()
                .map(MonitoredService::getLastTelemetryAt)
                .filter(java.util.Objects::nonNull)
                .max(Instant::compareTo)
                .orElse(null);

        return new DashboardDtos.Summary(
                serviceRepository.countByOrganization_IdAndArchivedFalse(organizationId),
                serviceRepository.countByOrganization_IdAndHealthStatusAndArchivedFalse(organizationId, HealthStatus.HEALTHY),
                serviceRepository.countByOrganization_IdAndHealthStatusAndArchivedFalse(organizationId, HealthStatus.DEGRADED),
                serviceRepository.countByOrganization_IdAndHealthStatusAndArchivedFalse(organizationId, HealthStatus.DOWN),
                incidentRepository.countByOrganization_IdAndStatusIn(organizationId, ACTIVE_STATUSES),
                incidentRepository.countByOrganization_IdAndStatusInAndSeverityIn(
                        organizationId, ACTIVE_STATUSES, EnumSet.of(IncidentSeverity.CRITICAL)),
                incidentRepository.countByOrganization_IdAndStatus(organizationId, IncidentStatus.RESOLVED),
                averageResolutionMinutesOrNull(organizationId),
                approvalRepository.countByStatusAndIncident_Organization_Id(ApprovalStatus.PENDING, organizationId),
                serviceRepository.countByOrganization_IdAndArchivedFalseAndLastTelemetryAtIsNotNull(organizationId),
                telemetryEventRepository.countByOrganization_IdAndOccurredAtAfter(organizationId, since)
                        + logRepository.countByOrganization_IdAndOccurredAtAfter(organizationId, since),
                metricRepository.countByOrganization_IdAndOccurredAtAfter(organizationId, since),
                lastTelemetryAt,
                incidentRepository.findTop8ByOrganization_IdOrderByCreatedAtDesc(organizationId).stream()
                        .map(IncidentDtos.IncidentSummary::from)
                        .toList(),
                telemetryEventRepository.findTop10ByOrganization_IdOrderByOccurredAtDesc(organizationId).stream()
                        .map(TelemetryDtos.TelemetryEventView::from)
                        .toList(),
                auditService.recentActivity().stream().map(AuditDtos.AuditEntry::from).toList());
    }

    @Transactional(readOnly = true)
    public DashboardDtos.Metrics metrics() {
        Long organizationId = tenantContext.requireOrganizationId();

        List<DashboardDtos.HealthSlice> health = new ArrayList<>();
        for (HealthStatus status : HealthStatus.values()) {
            health.add(new DashboardDtos.HealthSlice(
                    status.name(),
                    serviceRepository.countByOrganization_IdAndHealthStatusAndArchivedFalse(organizationId, status)));
        }

        List<Incident> activeIncidents = incidentRepository
                .findByOrganization_IdAndStatusInAndCreatedAtAfter(organizationId, ACTIVE_STATUSES, Instant.EPOCH);
        Map<IncidentSeverity, Long> severityCounts = new LinkedHashMap<>();
        for (IncidentSeverity severity : IncidentSeverity.values()) {
            severityCounts.put(severity, 0L);
        }
        for (Incident incident : activeIncidents) {
            severityCounts.merge(incident.getSeverity(), 1L, Long::sum);
        }
        List<DashboardDtos.SeveritySlice> severity = severityCounts.entrySet().stream()
                .map(entry -> new DashboardDtos.SeveritySlice(entry.getKey().name(), entry.getValue()))
                .toList();

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate start = today.minusDays(13);
        Instant startInstant = start.atStartOfDay(ZoneOffset.UTC).toInstant();

        Map<LocalDate, long[]> buckets = new LinkedHashMap<>();
        for (int i = 0; i < 14; i++) {
            buckets.put(start.plusDays(i), new long[]{0, 0});
        }
        for (Incident incident : incidentRepository.findByOrganization_IdAndCreatedAtAfter(organizationId, startInstant)) {
            LocalDate day = incident.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
            long[] bucket = buckets.get(day);
            if (bucket != null) {
                bucket[0]++;
            }
        }
        for (Incident incident : incidentRepository.findByOrganization_IdAndStatusAndResolvedAtAfter(
                organizationId, IncidentStatus.RESOLVED, startInstant)) {
            LocalDate day = incident.getResolvedAt().atZone(ZoneOffset.UTC).toLocalDate();
            long[] bucket = buckets.get(day);
            if (bucket != null) {
                bucket[1]++;
            }
        }
        List<DashboardDtos.TrendPoint> trend = buckets.entrySet().stream()
                .map(entry -> new DashboardDtos.TrendPoint(
                        entry.getKey().toString(), entry.getValue()[0], entry.getValue()[1]))
                .toList();

        return new DashboardDtos.Metrics(
                health,
                severity,
                trend,
                averageResolutionMinutesOrNull(organizationId),
                investigationRepository.countByIncident_Organization_IdAndCreatedAtAfter(
                        organizationId, Instant.now().minus(7, ChronoUnit.DAYS)));
    }

    private Double averageResolutionMinutesOrNull(Long organizationId) {
        OptionalDouble average = averageResolutionMinutes(organizationId);
        return average.isPresent() ? Math.round(average.getAsDouble() * 10.0) / 10.0 : null;
    }

    private OptionalDouble averageResolutionMinutes(Long organizationId) {
        List<Incident> resolved = incidentRepository
                .findByOrganization_IdAndStatusAndResolvedAtIsNotNull(organizationId, IncidentStatus.RESOLVED);
        return resolved.stream()
                .filter(incident -> incident.getResolvedAt() != null)
                .mapToLong(incident -> Duration.between(incident.getCreatedAt(), incident.getResolvedAt()).toMinutes())
                .filter(minutes -> minutes >= 0)
                .average();
    }
}
