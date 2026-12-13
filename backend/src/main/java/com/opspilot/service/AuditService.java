package com.opspilot.service;

import com.opspilot.domain.AuditLog;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.repository.AuditLogRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.SecurityUser;
import com.opspilot.security.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int MAX_DETAILS_LENGTH = 1900;

    private final AuditLogRepository auditLogRepository;
    private final TenantContext tenantContext;
    private final UserRepository userRepository;

    public AuditService(
            AuditLogRepository auditLogRepository,
            TenantContext tenantContext,
            UserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.tenantContext = tenantContext;
        this.userRepository = userRepository;
    }

    /**
     * Audit records are written in their own transaction so that denials and failed
     * attempts are retained even when the surrounding business transaction rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(
            Long actorId,
            String actorEmail,
            String action,
            String entityType,
            String entityId,
            AuditOutcome outcome,
            String details,
            String ipAddress) {
        // Normal authenticated requests resolve the tenant from the security context.
        // Background/system writes (login, registration, telemetry) do not have a
        // principal, so fall back to the organization of a known actor. Never accept
        // an organization id from request input.
        Long organizationId = tenantContext.optionalOrganizationId();
        if (organizationId == null && actorId != null) {
            organizationId = userRepository.findOrganizationIdById(actorId).orElse(null);
        }
        persist(organizationId, actorId, actorEmail, action, entityType, entityId, outcome, details, ipAddress);
    }

    /**
     * Writes an organization-owned audit record for an internal workflow that has no
     * authenticated user principal (for example service-credential telemetry). The
     * caller must derive the organization from a trusted relationship such as the
     * ingestion credential's service; this method is not exposed over HTTP.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordForOrganization(
            Long organizationId,
            Long actorId,
            String actorEmail,
            String action,
            String entityType,
            String entityId,
            AuditOutcome outcome,
            String details,
            String ipAddress) {
        persist(organizationId, actorId, actorEmail, action, entityType, entityId, outcome, details, ipAddress);
    }

    private void persist(
            Long organizationId,
            Long actorId,
            String actorEmail,
            String action,
            String entityType,
            String entityId,
            AuditOutcome outcome,
            String details,
            String ipAddress) {
        try {
            AuditLog entry = new AuditLog();
            entry.setActorId(actorId);
            entry.setActorEmail(actorEmail == null || actorEmail.isBlank() ? "anonymous" : actorEmail);
            entry.setAction(trim(action, 80));
            entry.setEntityType(trim(entityType, 60));
            entry.setEntityId(entityId == null ? null : trim(entityId, 60));
            entry.setOutcome(outcome);
            entry.setDetails(details == null ? null : trim(details, MAX_DETAILS_LENGTH));
            entry.setIpAddress(ipAddress == null ? null : trim(ipAddress, 64));
            entry.setOrganizationId(organizationId);
            auditLogRepository.save(entry);
        } catch (RuntimeException exception) {
            // Auditing must never crash the caller; surface the failure in application logs.
            log.error("Failed to persist audit record action={} entity={}", action, entityType, exception);
        }
    }

    public void record(String action, String entityType, String entityId, AuditOutcome outcome, String details, String ipAddress) {
        record(null, "anonymous", action, entityType, entityId, outcome, details, ipAddress);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> search(
            String action,
            String actorEmail,
            String entityType,
            AuditOutcome outcome,
            Instant from,
            Instant to,
            Pageable pageable) {
        Long organizationId = tenantContext.optionalOrganizationId();
        Specification<AuditLog> specification = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            if (organizationId != null) {
                predicates.add(cb.equal(root.get("organizationId"), organizationId));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("action")), "%" + action.toLowerCase() + "%"));
            }
            if (actorEmail != null && !actorEmail.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("actorEmail")), "%" + actorEmail.toLowerCase() + "%"));
            }
            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("entityType")), entityType.toUpperCase()));
            }
            if (outcome != null) {
                predicates.add(cb.equal(root.get("outcome"), outcome));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return auditLogRepository.findAll(specification, pageable);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> recentActivity() {
        Long organizationId = tenantContext.optionalOrganizationId();
        if (organizationId == null) {
            return auditLogRepository.findTop8ByOrderByCreatedAtDesc();
        }
        return auditLogRepository.findTop8ByOrganizationIdOrderByCreatedAtDesc(organizationId);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> entityHistory(String entityType, Long entityId) {
        Long organizationId = tenantContext.optionalOrganizationId();
        if (organizationId == null) {
            return auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtAsc(entityType, String.valueOf(entityId));
        }
        return auditLogRepository.findByOrganizationIdAndEntityTypeAndEntityIdOrderByCreatedAtAsc(
                organizationId, entityType, String.valueOf(entityId));
    }

    public void recordUserAction(SecurityUser actor, String action, String entityType, Long entityId, AuditOutcome outcome, String details, String ipAddress) {
        record(actor.id(), actor.email(), action, entityType, entityId == null ? null : String.valueOf(entityId), outcome, details, ipAddress);
    }

    private String trim(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
