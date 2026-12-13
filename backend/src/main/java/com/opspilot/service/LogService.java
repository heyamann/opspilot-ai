package com.opspilot.service;

import com.opspilot.api.dto.LogDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.security.TenantContext;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class LogService {

    private final ApplicationLogRepository logRepository;
    private final IncidentRepository incidentRepository;
    private final TenantContext tenantContext;

    public LogService(
            ApplicationLogRepository logRepository,
            IncidentRepository incidentRepository,
            TenantContext tenantContext) {
        this.logRepository = logRepository;
        this.incidentRepository = incidentRepository;
        this.tenantContext = tenantContext;
    }

    @Transactional(readOnly = true)
    public PageResponse<LogDtos.LogEntry> search(
            String query,
            Long serviceId,
            Long incidentId,
            LogSeverity severity,
            String traceId,
            String logger,
            String environment,
            Instant from,
            Instant to,
            Pageable pageable) {

        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.badRequest("INVALID_TIME_RANGE", "'from' must be before 'to'");
        }

        Long organizationId = tenantContext.requireOrganizationId();

        Specification<ApplicationLog> specification = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organization").get("id"), organizationId));
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("message")), pattern),
                        cb.like(cb.lower(root.get("eventType")), pattern),
                        cb.like(cb.lower(root.get("requestId")), pattern),
                        cb.like(cb.lower(root.get("errorCode")), pattern),
                        cb.like(cb.lower(root.get("logger")), pattern),
                        cb.like(cb.lower(root.get("exceptionClass")), pattern),
                        cb.like(cb.lower(root.get("traceId")), pattern)));
            }
            if (serviceId != null) {
                predicates.add(cb.equal(root.get("service").get("id"), serviceId));
            }
            if (incidentId != null) {
                predicates.add(cb.equal(root.get("incident").get("id"), incidentId));
            }
            if (severity != null) {
                predicates.add(cb.equal(root.get("severity"), severity));
            }
            if (traceId != null && !traceId.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("traceId")), traceId.trim().toLowerCase()));
            }
            if (logger != null && !logger.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("logger")), "%" + logger.trim().toLowerCase() + "%"));
            }
            if (environment != null && !environment.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("environment")), environment.trim().toUpperCase()));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("occurredAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<ApplicationLog> page = logRepository.findAll(specification, pageable);
        return PageResponse.from(page, LogDtos.LogEntry::from);
    }

    @Transactional(readOnly = true)
    public List<LogDtos.LogEntry> forIncident(Long incidentId) {
        requireIncident(incidentId);
        return logRepository.findTop50ByIncident_IdOrderByOccurredAtDesc(incidentId).stream()
                .map(LogDtos.LogEntry::from)
                .toList();
    }

    private Incident requireIncident(Long incidentId) {
        Long organizationId = tenantContext.requireOrganizationId();
        return incidentRepository.findByIdAndOrganization_Id(incidentId, organizationId)
                .orElseThrow(() -> ApiException.notFound("INCIDENT_NOT_FOUND", "Incident " + incidentId + " was not found"));
    }
}
