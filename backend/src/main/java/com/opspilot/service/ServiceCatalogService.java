package com.opspilot.service;

import com.opspilot.api.dto.LogDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.dto.ServiceDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.IngestionCredential;
import com.opspilot.domain.MetricSample;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.ServiceDependency;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IngestionCredentialRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.MetricSampleRepository;
import com.opspilot.repository.ServiceDependencyRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.repository.TelemetryEventRepository;
import com.opspilot.security.SecurityUser;
import com.opspilot.security.TenantContext;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ServiceCatalogService {

    private static final Set<IncidentStatus> ACTIVE_STATUSES =
            EnumSet.of(IncidentStatus.OPEN, IncidentStatus.INVESTIGATING, IncidentStatus.MITIGATING);

    private final ServiceRepository serviceRepository;
    private final ServiceDependencyRepository dependencyRepository;
    private final IncidentRepository incidentRepository;
    private final ApplicationLogRepository logRepository;
    private final TelemetryEventRepository telemetryEventRepository;
    private final MetricSampleRepository metricRepository;
    private final IngestionCredentialRepository credentialRepository;
    private final ServiceCredentialService credentialService;
    private final OrganizationService organizationService;
    private final AuditService auditService;
    private final TenantContext tenantContext;

    public ServiceCatalogService(
            ServiceRepository serviceRepository,
            ServiceDependencyRepository dependencyRepository,
            IncidentRepository incidentRepository,
            ApplicationLogRepository logRepository,
            TelemetryEventRepository telemetryEventRepository,
            MetricSampleRepository metricRepository,
            IngestionCredentialRepository credentialRepository,
            ServiceCredentialService credentialService,
            OrganizationService organizationService,
            AuditService auditService,
            TenantContext tenantContext) {
        this.serviceRepository = serviceRepository;
        this.dependencyRepository = dependencyRepository;
        this.incidentRepository = incidentRepository;
        this.logRepository = logRepository;
        this.telemetryEventRepository = telemetryEventRepository;
        this.metricRepository = metricRepository;
        this.credentialRepository = credentialRepository;
        this.credentialService = credentialService;
        this.organizationService = organizationService;
        this.auditService = auditService;
        this.tenantContext = tenantContext;
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceDtos.ServiceSummary> list(
            String query,
            ServiceEnvironment environment,
            HealthStatus healthStatus,
            boolean includeArchived,
            Pageable pageable) {

        Long organizationId = tenantContext.requireOrganizationId();
        Map<Long, Boolean> credentialPresence = credentialPresence(organizationId);

        Specification<MonitoredService> specification = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organization").get("id"), organizationId));
            if (!includeArchived) {
                predicates.add(cb.isFalse(root.get("archived")));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("description")), pattern),
                        cb.like(cb.lower(root.get("owningTeam")), pattern)));
            }
            if (environment != null) {
                predicates.add(cb.equal(root.get("environment"), environment));
            }
            if (healthStatus != null) {
                predicates.add(cb.equal(root.get("healthStatus"), healthStatus));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<MonitoredService> page = serviceRepository.findAll(specification, pageable);
        Map<Long, Long> activeCounts = activeIncidentCounts(organizationId);
        return PageResponse.from(page, service -> ServiceDtos.ServiceSummary.from(
                service,
                activeCounts.getOrDefault(service.getId(), 0L),
                connectionStatus(service, credentialPresence.getOrDefault(service.getId(), false))));
    }

    @Transactional(readOnly = true)
    public ServiceDtos.ServiceDetail get(Long serviceId) {
        MonitoredService service = requireService(serviceId);
        List<ServiceDtos.DependencyView> dependencies = dependencyRepository
                .findByService_IdOrderByDependsOnService_NameAsc(serviceId).stream()
                .map(dependency -> new ServiceDtos.DependencyView(
                        dependency.getDependsOnService().getId(),
                        dependency.getDependsOnService().getName(),
                        dependency.getDependsOnService().getHealthStatus(),
                        dependency.getDependencyType()))
                .toList();

        List<Incident> recentIncidents = incidentRepository.findTop5ByService_IdOrderByCreatedAtDesc(serviceId);
        List<ApplicationLog> recentLogs = logRepository.findTop5ByService_IdOrderByOccurredAtDesc(serviceId);
        boolean hasCredential = !credentialRepository.findByService_IdOrderByCreatedAtDesc(serviceId).isEmpty();

        return new ServiceDtos.ServiceDetail(
                ServiceDtos.ServiceSummary.from(service,
                        incidentRepository.countByService_IdAndStatusIn(serviceId, ACTIVE_STATUSES),
                        connectionStatus(service, hasCredential)),
                dependencies,
                recentIncidents.stream().map(com.opspilot.api.dto.IncidentDtos.IncidentSummary::from).toList(),
                recentLogs.stream().map(LogDtos.LogEntry::from).toList(),
                incidentRepository.countByService_IdAndStatusNot(serviceId, IncidentStatus.RESOLVED)
                        + incidentRepository.countByService_IdAndStatus(serviceId, IncidentStatus.RESOLVED),
                incidentRepository.countByService_IdAndStatus(serviceId, IncidentStatus.RESOLVED));
    }

    @Transactional(readOnly = true)
    public List<ServiceDtos.DependencyView> dependencies(Long serviceId) {
        requireService(serviceId);
        return dependencyRepository.findByService_IdOrderByDependsOnService_NameAsc(serviceId).stream()
                .map(dependency -> new ServiceDtos.DependencyView(
                        dependency.getDependsOnService().getId(),
                        dependency.getDependsOnService().getName(),
                        dependency.getDependsOnService().getHealthStatus(),
                        dependency.getDependencyType()))
                .toList();
    }

    /**
     * Stored metric samples for a service over a bounded window (1 hour to 30 days),
     * grouped by metric name in occurrence order. No infrastructure is contacted.
     */
    @Transactional(readOnly = true)
    public ServiceDtos.HealthHistory healthHistory(Long serviceId, int hours) {
        MonitoredService service = requireService(serviceId);
        int windowHours = Math.min(Math.max(hours, 1), 24 * 30);
        Instant to = Instant.now();
        Instant from = to.minus(windowHours, ChronoUnit.HOURS);

        List<MetricSample> samples =
                metricRepository.findByService_IdAndOccurredAtAfterOrderByOccurredAtAsc(serviceId, from);

        Map<String, List<ServiceDtos.HealthPoint>> pointsByMetric = new java.util.LinkedHashMap<>();
        Map<String, String> unitByMetric = new HashMap<>();
        for (MetricSample sample : samples) {
            pointsByMetric.computeIfAbsent(sample.getMetricName(), ignored -> new ArrayList<>())
                    .add(new ServiceDtos.HealthPoint(sample.getOccurredAt(), sample.getValue()));
            unitByMetric.putIfAbsent(sample.getMetricName(), sample.getUnit());
        }

        List<ServiceDtos.HealthSeries> series = pointsByMetric.entrySet().stream()
                .map(entry -> new ServiceDtos.HealthSeries(
                        entry.getKey(), unitByMetric.get(entry.getKey()), List.copyOf(entry.getValue())))
                .toList();

        int syntheticSamples = (int) samples.stream().filter(MetricSample::isSynthetic).count();

        return new ServiceDtos.HealthHistory(
                service.getId(),
                service.getName(),
                service.getHealthStatus(),
                from,
                to,
                windowHours,
                samples.size(),
                syntheticSamples,
                series);
    }

    @Transactional(readOnly = true)
    public ServiceDtos.IntegrationView integration(Long serviceId) {
        MonitoredService service = requireService(serviceId);
        List<ServiceDtos.CredentialView> credentials = credentialService.list(service);
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);
        boolean hasCredential = credentials.stream().anyMatch(ServiceDtos.CredentialView::active);
        String status = connectionStatus(service, hasCredential);

        return new ServiceDtos.IntegrationView(
                ServiceDtos.ServiceSummary.from(service,
                        incidentRepository.countByService_IdAndStatusIn(serviceId, ACTIVE_STATUSES), status),
                credentials,
                service.getLastTelemetryAt(),
                telemetryEventRepository.countByService_IdAndOccurredAtAfter(serviceId, since),
                metricRepository.countByService_IdAndOccurredAtAfter(serviceId, since),
                status,
                connectionDetail(service, hasCredential),
                service.getLastIngestionErrorAt(),
                service.getLastIngestionError(),
                service.isIngestionEnabled(),
                "/api/ingestion/v1",
                quickstart(service));
    }

    @Transactional
    public ServiceDtos.CredentialCreated createCredential(
            Long serviceId, ServiceDtos.CreateCredentialRequest request, SecurityUser actor, String ipAddress) {
        MonitoredService service = requireService(serviceId);
        return credentialService.create(service, request == null ? null : request.name(), actor, ipAddress);
    }

    @Transactional
    public ServiceDtos.CredentialView revokeCredential(
            Long serviceId, Long credentialId, SecurityUser actor, String ipAddress) {
        MonitoredService service = requireService(serviceId);
        return credentialService.revoke(service, credentialId, actor, ipAddress);
    }

    @Transactional
    public ServiceDtos.IntegrationView setIngestionEnabled(
            Long serviceId, boolean enabled, SecurityUser actor, String ipAddress) {
        MonitoredService service = requireService(serviceId);
        service.setIngestionEnabled(enabled);
        serviceRepository.save(service);
        auditService.record(actor.id(), actor.email(),
                enabled ? "INGESTION_ENABLED" : "INGESTION_DISABLED", "SERVICE",
                String.valueOf(serviceId), AuditOutcome.SUCCESS, service.getName(), ipAddress);
        return integration(serviceId);
    }

    @Transactional
    public ServiceDtos.ServiceSummary create(ServiceDtos.ServiceRequest request, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        if (serviceRepository.existsByOrganization_IdAndNameIgnoreCase(organizationId, request.name().trim())) {
            throw ApiException.conflict("SERVICE_EXISTS", "A service with this name already exists in your organization");
        }
        MonitoredService service = new MonitoredService();
        service.setOrganization(organizationService.requireOrganization(organizationId));
        apply(service, request);
        service.setLastHealthCheckAt(Instant.now());
        MonitoredService saved = serviceRepository.save(service);
        replaceDependencies(saved, request.dependencyIds());

        auditService.record(actor.id(), actor.email(), "SERVICE_CREATED", "SERVICE", String.valueOf(saved.getId()),
                AuditOutcome.SUCCESS, saved.getName() + " (" + saved.getEnvironment() + ")", ipAddress);
        return ServiceDtos.ServiceSummary.from(saved, 0L, "NOT_CONFIGURED");
    }

    @Transactional
    public ServiceDtos.ServiceSummary update(Long serviceId, ServiceDtos.ServiceRequest request, SecurityUser actor, String ipAddress) {
        MonitoredService service = requireService(serviceId);
        Long organizationId = tenantContext.requireOrganizationId();
        if (!service.getName().equalsIgnoreCase(request.name().trim())
                && serviceRepository.existsByOrganization_IdAndNameIgnoreCase(organizationId, request.name().trim())) {
            throw ApiException.conflict("SERVICE_EXISTS", "A service with this name already exists in your organization");
        }
        apply(service, request);
        serviceRepository.save(service);
        replaceDependencies(service, request.dependencyIds());

        auditService.record(actor.id(), actor.email(), "SERVICE_UPDATED", "SERVICE", String.valueOf(serviceId),
                AuditOutcome.SUCCESS, service.getName() + " (" + service.getEnvironment() + ")", ipAddress);
        return ServiceDtos.ServiceSummary.from(service,
                incidentRepository.countByService_IdAndStatusIn(serviceId, ACTIVE_STATUSES),
                connectionStatus(service, credentialService.activeCredentialCount(service) > 0));
    }

    @Transactional
    public ServiceDtos.ServiceSummary archive(Long serviceId, SecurityUser actor, String ipAddress) {
        MonitoredService service = requireService(serviceId);
        if (service.isArchived()) {
            throw ApiException.conflict("SERVICE_ALREADY_ARCHIVED", "This service is already archived");
        }
        service.setArchived(true);
        serviceRepository.save(service);
        auditService.record(actor.id(), actor.email(), "SERVICE_ARCHIVED", "SERVICE", String.valueOf(serviceId),
                AuditOutcome.SUCCESS, service.getName(), ipAddress);
        return ServiceDtos.ServiceSummary.from(service,
                incidentRepository.countByService_IdAndStatusIn(serviceId, ACTIVE_STATUSES),
                connectionStatus(service, credentialService.activeCredentialCount(service) > 0));
    }

    /**
     * Health check derived from stored telemetry: the error ratio of the last 24 hours
     * of persisted application logs. No infrastructure is contacted.
     */
    @Transactional
    public ServiceDtos.HealthCheckResponse runHealthCheck(Long serviceId, SecurityUser actor, String ipAddress) {
        MonitoredService service = requireService(serviceId);
        if (service.isArchived()) {
            throw ApiException.conflict("SERVICE_ARCHIVED", "Archived services cannot be health checked");
        }
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);
        long total = logRepository.countByService_IdAndOccurredAtAfter(serviceId, since);
        long errors = logRepository.countByService_IdAndOccurredAtAfterAndSeverityIn(
                serviceId, since, EnumSet.of(LogSeverity.ERROR, LogSeverity.FATAL));
        double errorRate = total == 0 ? 0.0 : (double) errors / total;

        HealthStatus previous = service.getHealthStatus();
        HealthStatus current;
        String rationale;
        if (total == 0) {
            current = HealthStatus.HEALTHY;
            rationale = "No stored telemetry in the last 24 hours; service is assumed healthy.";
        } else if (errorRate >= 0.25) {
            current = HealthStatus.DOWN;
            rationale = String.format("%d of %d events were errors (%.1f%%), above the 25%% outage threshold.",
                    errors, total, errorRate * 100);
        } else if (errorRate >= 0.08) {
            current = HealthStatus.DEGRADED;
            rationale = String.format("%d of %d events were errors (%.1f%%), above the 8%% degraded threshold.",
                    errors, total, errorRate * 100);
        } else {
            current = HealthStatus.HEALTHY;
            rationale = String.format("%d of %d events were errors (%.1f%%), within the healthy threshold.",
                    errors, total, errorRate * 100);
        }

        service.setHealthStatus(current);
        service.setLastHealthCheckAt(Instant.now());
        serviceRepository.save(service);

        auditService.record(actor.id(), actor.email(), "SERVICE_HEALTH_CHECKED", "SERVICE", String.valueOf(serviceId),
                AuditOutcome.SUCCESS, previous + " -> " + current + ". " + rationale, ipAddress);

        return new ServiceDtos.HealthCheckResponse(
                serviceId, previous, current, rationale, service.getLastHealthCheckAt(), errors, total);
    }

    @Transactional(readOnly = true)
    public MonitoredService requireService(Long serviceId) {
        Long organizationId = tenantContext.requireOrganizationId();
        return serviceRepository.findByIdAndOrganization_Id(serviceId, organizationId)
                .orElseThrow(() -> ApiException.notFound("SERVICE_NOT_FOUND", "Service " + serviceId + " was not found"));
    }

    public static Set<IncidentStatus> activeStatuses() {
        return ACTIVE_STATUSES;
    }

    public String connectionStatus(MonitoredService service, boolean hasCredential) {
        if (!service.isIngestionEnabled()) {
            return "DISABLED";
        }
        if (!hasCredential) {
            return "NOT_CONFIGURED";
        }
        if (service.getLastIngestionErrorAt() != null
                && (service.getLastTelemetryAt() == null
                    || service.getLastIngestionErrorAt().isAfter(service.getLastTelemetryAt()))) {
            String error = service.getLastIngestionError();
            return error != null && error.startsWith("AUTH_FAILED") ? "AUTH_FAILED" : "INGESTION_ERROR";
        }
        if (service.getLastTelemetryAt() == null) {
            return "NO_TELEMETRY";
        }
        if (service.getLastTelemetryAt().isBefore(Instant.now().minus(Duration.ofHours(24)))) {
            return "STALE";
        }
        return "CONNECTED";
    }

    private String connectionDetail(MonitoredService service, boolean hasCredential) {
        return switch (connectionStatus(service, hasCredential)) {
            case "DISABLED" -> "Ingestion is disabled for this service; credentials are rejected.";
            case "NOT_CONFIGURED" -> "No ingestion credential exists yet. Create one to connect an application.";
            case "AUTH_FAILED" -> "The last ingestion attempt was rejected because the credential is invalid or revoked.";
            case "INGESTION_ERROR" -> "The last ingestion attempt failed: "
                    + (service.getLastIngestionError() == null ? "unknown error" : service.getLastIngestionError());
            case "NO_TELEMETRY" -> "A credential exists but no telemetry has been received yet.";
            case "STALE" -> "Telemetry was received but nothing arrived in the last 24 hours.";
            default -> "Telemetry is arriving from a connected application.";
        };
    }

    private Map<Long, Boolean> credentialPresence(Long organizationId) {
        Map<Long, Boolean> presence = new HashMap<>();
        for (IngestionCredential credential : credentialRepository.findByOrganization_IdOrderByCreatedAtDesc(organizationId)) {
            if (credential.isActive()) {
                presence.put(credential.getService().getId(), true);
            } else {
                presence.putIfAbsent(credential.getService().getId(), false);
            }
        }
        return presence;
    }

    private Map<Long, Long> activeIncidentCounts(Long organizationId) {
        Map<Long, Long> counts = new HashMap<>();
        for (Incident incident : incidentRepository.findByOrganization_IdAndStatusInAndCreatedAtAfter(
                organizationId, ACTIVE_STATUSES, Instant.EPOCH)) {
            counts.merge(incident.getService().getId(), 1L, Long::sum);
        }
        return counts;
    }

    private List<String> quickstart(MonitoredService service) {
        return List.of(
                "export OPSPILOT_INGESTION_ENDPOINT=http://localhost:8080/api/ingestion/v1",
                "export OPSPILOT_INGESTION_KEY=<the key shown once at creation>",
                "curl -X POST \"$OPSPILOT_INGESTION_ENDPOINT/logs\" -H \"X-Ingestion-Key: $OPSPILOT_INGESTION_KEY\" "
                        + "-H 'Content-Type: application/json' -d '{\"records\":[{\"timestamp\":\""
                        + Instant.now() + "\",\"level\":\"ERROR\",\"message\":\"checkout failed\","
                        + "\"logger\":\"demo\",\"environment\":\"" + service.getEnvironment() + "\"}]}'",
                "cd sample-service && OPSPILOT_INGESTION_KEY=... mvn spring-boot:run");
    }

    private void apply(MonitoredService service, ServiceDtos.ServiceRequest request) {
        service.setName(request.name().trim());
        service.setDescription(request.description().trim());
        service.setEnvironment(request.environment());
        service.setOwningTeam(request.owningTeam().trim());
        if (request.healthStatus() != null) {
            service.setHealthStatus(request.healthStatus());
        }
    }

    private void replaceDependencies(MonitoredService service, List<Long> dependencyIds) {
        dependencyRepository.deleteByService_Id(service.getId());
        if (dependencyIds == null || dependencyIds.isEmpty()) {
            return;
        }
        Set<Long> unique = new HashSet<>(dependencyIds);
        unique.remove(service.getId());
        for (Long dependencyId : unique) {
            MonitoredService dependency = requireService(dependencyId);
            ServiceDependency link = new ServiceDependency();
            link.setService(service);
            link.setDependsOnService(dependency);
            link.setDependencyType(com.opspilot.domain.enums.DependencyType.SYNC);
            dependencyRepository.save(link);
        }
    }
}
