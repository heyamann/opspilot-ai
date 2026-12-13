package com.opspilot.service;

import com.opspilot.api.dto.IncidentDtos;
import com.opspilot.api.dto.OrganizationDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.dto.UserDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.AuditLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.IncidentComment;
import com.opspilot.domain.IncidentEvent;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentCommentRepository;
import com.opspilot.repository.IncidentEventRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.InvestigationRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.SecurityUser;
import com.opspilot.security.TenantContext;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

@Service
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final IncidentCommentRepository commentRepository;
    private final IncidentEventRepository eventRepository;
    private final UserRepository userRepository;
    private final InvestigationRepository investigationRepository;
    private final ServiceCatalogService serviceCatalogService;
    private final OrganizationService organizationService;
    private final AuditService auditService;
    private final ApplicationLogRepository logRepository;
    private final TenantContext tenantContext;

    public IncidentService(
            IncidentRepository incidentRepository,
            IncidentCommentRepository commentRepository,
            IncidentEventRepository eventRepository,
            UserRepository userRepository,
            InvestigationRepository investigationRepository,
            ServiceCatalogService serviceCatalogService,
            OrganizationService organizationService,
            AuditService auditService,
            ApplicationLogRepository logRepository,
            TenantContext tenantContext) {
        this.incidentRepository = incidentRepository;
        this.commentRepository = commentRepository;
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
        this.investigationRepository = investigationRepository;
        this.serviceCatalogService = serviceCatalogService;
        this.organizationService = organizationService;
        this.auditService = auditService;
        this.logRepository = logRepository;
        this.tenantContext = tenantContext;
    }

    @Transactional(readOnly = true)
    public PageResponse<IncidentDtos.IncidentSummary> list(
            String query,
            IncidentStatus status,
            IncidentSeverity severity,
            Long serviceId,
            Long assigneeId,
            Pageable pageable) {

        Long organizationId = tenantContext.requireOrganizationId();
        Specification<Incident> specification = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organization").get("id"), organizationId));
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("reference")), pattern),
                        cb.like(cb.lower(root.get("description")), pattern),
                        cb.like(cb.lower(root.get("service").get("name")), pattern)));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (severity != null) {
                predicates.add(cb.equal(root.get("severity"), severity));
            }
            if (serviceId != null) {
                predicates.add(cb.equal(root.get("service").get("id"), serviceId));
            }
            if (assigneeId != null) {
                predicates.add(cb.equal(root.get("assignedEngineer").get("id"), assigneeId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Incident> page = incidentRepository.findAll(specification, pageable);
        return PageResponse.from(page, IncidentDtos.IncidentSummary::from);
    }

    @Transactional(readOnly = true)
    public IncidentDtos.IncidentDetail get(Long incidentId) {
        Incident incident = requireIncident(incidentId);
        List<IncidentDtos.HistoryEntry> history = auditService.entityHistory("INCIDENT", incidentId).stream()
                .map(this::toHistory)
                .toList();
        List<IncidentDtos.CommentView> comments = commentRepository
                .findByIncident_IdOrderByCreatedAtAsc(incidentId).stream()
                .map(IncidentDtos.CommentView::from)
                .toList();
        List<IncidentDtos.TimelineEntry> timeline = eventRepository
                .findByIncident_IdOrderByOccurredAtAsc(incidentId).stream()
                .map(IncidentDtos.TimelineEntry::from)
                .toList();

        return new IncidentDtos.IncidentDetail(
                IncidentDtos.IncidentSummary.from(incident),
                incident.getDescription(),
                List.copyOf(incident.getStatus().allowedTransitions()),
                history,
                comments,
                timeline,
                investigationRepository.countByIncident_Id(incidentId),
                incident.getStatus() == IncidentStatus.RESOLVED);
    }

    @Transactional
    public IncidentDtos.IncidentDetail create(IncidentDtos.CreateIncidentRequest request, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        MonitoredService service = serviceCatalogService.requireService(request.serviceId());
        if (service.isArchived()) {
            throw ApiException.conflict("SERVICE_ARCHIVED", "Incidents cannot be opened against an archived service");
        }

        Incident incident = new Incident();
        incident.setOrganization(service.getOrganization());
        incident.setTitle(request.title().trim());
        incident.setDescription(request.description().trim());
        incident.setSeverity(request.severity());
        incident.setStatus(IncidentStatus.OPEN);
        incident.setService(service);
        incident.setSource("MANUAL");
        incident.setLastSeenAt(Instant.now());
        // Short-lived placeholder: the readable reference is derived from the id below.
        incident.setReference("TMP-" + UUID.randomUUID().toString().substring(0, 8));
        if (request.assigneeId() != null) {
            incident.setAssignedEngineer(requireAssignableEngineer(request.assigneeId(), organizationId));
        }
        Incident saved = incidentRepository.save(incident);
        saved.setReference("INC-" + (1000 + saved.getId()));
        incidentRepository.save(saved);
        timeline(saved, "INCIDENT_CREATED", actor.email(), "Incident opened manually by " + actor.email());

        auditService.record(actor.id(), actor.email(), "INCIDENT_CREATED", "INCIDENT", String.valueOf(saved.getId()),
                AuditOutcome.SUCCESS, saved.getReference() + " " + saved.getSeverity() + " on " + service.getName(), ipAddress);

        return get(saved.getId());
    }

    @Transactional
    public IncidentDtos.IncidentDetail update(Long incidentId, IncidentDtos.UpdateIncidentRequest request, SecurityUser actor, String ipAddress) {
        Incident incident = requireIncident(incidentId);
        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            throw ApiException.conflict("INCIDENT_RESOLVED", "Resolved incidents are immutable. Reopen the incident to edit it.");
        }
        StringBuilder changes = new StringBuilder();
        if (!incident.getTitle().equals(request.title().trim())) {
            changes.append("title updated; ");
        }
        if (!incident.getDescription().equals(request.description().trim())) {
            changes.append("description updated; ");
        }
        if (incident.getSeverity() != request.severity()) {
            changes.append("severity ").append(incident.getSeverity()).append(" -> ").append(request.severity()).append("; ");
        }
        incident.setTitle(request.title().trim());
        incident.setDescription(request.description().trim());
        incident.setSeverity(request.severity());
        incidentRepository.save(incident);

        if (!changes.isEmpty()) {
            timeline(incident, "INCIDENT_UPDATED", actor.email(), changes.toString().trim());
        }

        auditService.record(actor.id(), actor.email(), "INCIDENT_UPDATED", "INCIDENT", String.valueOf(incidentId),
                AuditOutcome.SUCCESS, changes.isEmpty() ? "No field changed" : changes.toString().trim(), ipAddress);
        return get(incidentId);
    }

    @Transactional
    public IncidentDtos.IncidentDetail changeStatus(Long incidentId, IncidentDtos.UpdateStatusRequest request, SecurityUser actor, String ipAddress) {
        Incident incident = requireIncident(incidentId);
        IncidentStatus current = incident.getStatus();
        IncidentStatus target = request.status();

        if (current == target) {
            throw ApiException.conflict("INCIDENT_ALREADY_IN_STATUS", "Incident is already " + current);
        }
        if (!current.canTransitionTo(target)) {
            throw ApiException.badRequest("INVALID_STATUS_TRANSITION",
                    "Transition " + current + " -> " + target + " is not allowed. Allowed: " + current.allowedTransitions());
        }

        incident.setStatus(target);
        if (target == IncidentStatus.RESOLVED) {
            incident.setResolvedAt(Instant.now());
        }
        incidentRepository.save(incident);

        String details = "status " + current + " -> " + target
                + (request.note() == null || request.note().isBlank() ? "" : ". Note: " + request.note().trim());
        timeline(incident, "STATUS_CHANGED", actor.email(), details);
        auditService.record(actor.id(), actor.email(), "INCIDENT_STATUS_CHANGED", "INCIDENT", String.valueOf(incidentId),
                AuditOutcome.SUCCESS, details, ipAddress);
        return get(incidentId);
    }

    @Transactional
    public IncidentDtos.IncidentDetail reopen(Long incidentId, IncidentDtos.ReopenRequest request, SecurityUser actor, String ipAddress) {
        Incident incident = requireIncident(incidentId);
        if (incident.getStatus() != IncidentStatus.RESOLVED) {
            throw ApiException.conflict("INCIDENT_NOT_RESOLVED", "Only resolved incidents can be reopened");
        }
        incident.setStatus(IncidentStatus.OPEN);
        incident.setResolvedAt(null);
        incident.setLastSeenAt(Instant.now());
        incidentRepository.save(incident);

        String note = request == null || request.note() == null || request.note().isBlank()
                ? "Incident reopened"
                : "Incident reopened. Note: " + request.note().trim();
        timeline(incident, "INCIDENT_REOPENED", actor.email(), note);
        auditService.record(actor.id(), actor.email(), "INCIDENT_REOPENED", "INCIDENT", String.valueOf(incidentId),
                AuditOutcome.SUCCESS, note, ipAddress);
        return get(incidentId);
    }

    @Transactional
    public IncidentDtos.IncidentDetail assign(Long incidentId, Long assigneeId, SecurityUser actor, String ipAddress) {
        Incident incident = requireIncident(incidentId);
        String previous = incident.getAssignedEngineer() == null ? "unassigned" : incident.getAssignedEngineer().getFullName();
        if (assigneeId == null) {
            incident.setAssignedEngineer(null);
        } else {
            incident.setAssignedEngineer(requireAssignableEngineer(assigneeId, tenantContext.requireOrganizationId()));
        }
        incidentRepository.save(incident);

        String now = incident.getAssignedEngineer() == null ? "unassigned" : incident.getAssignedEngineer().getFullName();
        timeline(incident, "ASSIGNED", actor.email(), previous + " -> " + now);
        auditService.record(actor.id(), actor.email(), "INCIDENT_ASSIGNED", "INCIDENT", String.valueOf(incidentId),
                AuditOutcome.SUCCESS, previous + " -> " + now, ipAddress);
        return get(incidentId);
    }

    @Transactional
    public IncidentDtos.CommentView addComment(Long incidentId, IncidentDtos.AddCommentRequest request, SecurityUser actor, String ipAddress) {
        Incident incident = requireIncident(incidentId);
        User author = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        IncidentComment comment = new IncidentComment();
        comment.setIncident(incident);
        comment.setAuthor(author);
        comment.setBody(request.body().trim());
        IncidentComment saved = commentRepository.save(comment);

        timeline(incident, "COMMENT", actor.email(), request.body().trim());
        auditService.record(actor.id(), actor.email(), "INCIDENT_COMMENTED", "INCIDENT", String.valueOf(incidentId),
                AuditOutcome.SUCCESS, "Comment #" + saved.getId(), ipAddress);
        return IncidentDtos.CommentView.from(saved);
    }

    @Transactional(readOnly = true)
    public Incident requireIncident(Long incidentId) {
        Long organizationId = tenantContext.requireOrganizationId();
        return incidentRepository.findByIdAndOrganization_Id(incidentId, organizationId)
                .orElseThrow(() -> ApiException.notFound("INCIDENT_NOT_FOUND", "Incident " + incidentId + " was not found"));
    }

    @Transactional(readOnly = true)
    public List<IncidentDtos.IncidentSummary> recentForService(Long serviceId) {
        return incidentRepository.findTop5ByService_IdOrderByCreatedAtDesc(serviceId).stream()
                .map(IncidentDtos.IncidentSummary::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UserDtos.UserSummary> assignableEngineers() {
        return organizationService.assignableEngineers().stream()
                .map(this::toUserSummary)
                .toList();
    }

    /** Attaches stored ERROR/FATAL logs of the affected service to an incident. */
    @Transactional
    public int attachSupportingLogs(Long incidentId, SecurityUser actor, String ipAddress) {
        Incident incident = requireIncident(incidentId);
        List<com.opspilot.domain.ApplicationLog> logs = logRepository
                .findByService_IdAndOccurredAtAfterOrderByOccurredAtDesc(
                        incident.getService().getId(),
                        incident.getCreatedAt().minusSeconds(600),
                        org.springframework.data.domain.PageRequest.of(0, 50));
        int attached = 0;
        for (com.opspilot.domain.ApplicationLog log : logs) {
            if (log.getSeverity() == LogSeverity.ERROR || log.getSeverity() == LogSeverity.FATAL) {
                log.setIncident(incident);
                logRepository.save(log);
                attached++;
            }
        }
        if (attached > 0) {
            timeline(incident, "LOGS_ATTACHED", actor.email(), attached + " supporting log events attached");
        }
        return attached;
    }

    private User requireAssignableEngineer(Long userId, Long organizationId) {
        User user = userRepository.findById(userId)
                .filter(candidate -> candidate.getOrganizationId() != null
                        && candidate.getOrganizationId().equals(organizationId))
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User " + userId + " was not found"));
        boolean member = organizationService.members().stream()
                .anyMatch(memberView -> memberView.userId().equals(userId)
                        && memberView.status() == com.opspilot.domain.enums.MembershipStatus.ACTIVE);
        if (!user.isActive() || !member
                || !EnumSet.of(com.opspilot.domain.enums.Role.ENGINEER, com.opspilot.domain.enums.Role.ADMIN)
                        .contains(user.getRole())) {
            throw ApiException.badRequest("INVALID_ASSIGNEE", "Assignees must be active engineers or administrators");
        }
        return user;
    }

    private UserDtos.UserSummary toUserSummary(OrganizationDtos.MemberView member) {
        return new UserDtos.UserSummary(
                member.userId(),
                member.email(),
                member.fullName(),
                member.role(),
                member.status() == com.opspilot.domain.enums.MembershipStatus.ACTIVE,
                tenantContext.optionalOrganizationId(),
                member.lastLoginAt(),
                member.joinedAt());
    }

    private void timeline(Incident incident, String eventType, String actor, String message) {
        IncidentEvent event = new IncidentEvent();
        event.setIncident(incident);
        event.setEventType(eventType);
        event.setActor(actor);
        event.setMessage(message.length() > 2000 ? message.substring(0, 2000) : message);
        event.setOccurredAt(Instant.now());
        eventRepository.save(event);
    }

    private IncidentDtos.HistoryEntry toHistory(AuditLog log) {
        return new IncidentDtos.HistoryEntry(
                log.getAction(), log.getActorEmail(), log.getOutcome(), log.getDetails(), log.getCreatedAt());
    }
}
