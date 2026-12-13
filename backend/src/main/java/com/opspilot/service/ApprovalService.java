package com.opspilot.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.api.dto.ApprovalDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.Investigation;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.RiskLevel;
import com.opspilot.domain.enums.Role;
import com.opspilot.investigation.ActionCatalog;
import com.opspilot.repository.ApprovalRequestRepository;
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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class ApprovalService {

    private static final long APPROVAL_WINDOW_HOURS = 24;

    private final ApprovalRequestRepository approvalRepository;
    private final InvestigationRepository investigationRepository;
    private final UserRepository userRepository;
    private final ActionCatalog actionCatalog;
    private final ExecutionService executionService;
    private final ApprovalExpiryService expiryService;
    private final ApprovalMapper approvalMapper;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;
    private final TenantContext tenantContext;

    public ApprovalService(
            ApprovalRequestRepository approvalRepository,
            InvestigationRepository investigationRepository,
            UserRepository userRepository,
            ActionCatalog actionCatalog,
            ExecutionService executionService,
            ApprovalExpiryService expiryService,
            ApprovalMapper approvalMapper,
            ObjectMapper objectMapper,
            AuditService auditService,
            TenantContext tenantContext) {
        this.approvalRepository = approvalRepository;
        this.investigationRepository = investigationRepository;
        this.userRepository = userRepository;
        this.actionCatalog = actionCatalog;
        this.executionService = executionService;
        this.expiryService = expiryService;
        this.approvalMapper = approvalMapper;
        this.objectMapper = objectMapper;
        this.auditService = auditService;
        this.tenantContext = tenantContext;
    }

    @Transactional
    public PageResponse<ApprovalDtos.ApprovalSummary> list(ApprovalStatus status, Long incidentId, Pageable pageable) {
        expiryService.expireDue();
        Long organizationId = tenantContext.requireOrganizationId();
        Specification<ApprovalRequest> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("incident").get("organization").get("id"), organizationId));
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (incidentId != null) {
                predicates.add(cb.equal(root.get("incident").get("id"), incidentId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<ApprovalRequest> page = approvalRepository.findAll(specification, pageable);
        return PageResponse.from(page, approvalMapper::toSummary);
    }

    @Transactional
    public ApprovalDtos.ApprovalDetail get(Long approvalId) {
        expiryService.expireDue();
        return buildDetail(requireApproval(approvalId));
    }

    private ApprovalDtos.ApprovalDetail buildDetail(ApprovalRequest approval) {
        return new ApprovalDtos.ApprovalDetail(
                approvalMapper.toSummary(approval),
                parseParameters(approval.getParameters()),
                approval.getInvestigation().getConfidence(),
                approvalMapper.executions(approval));
    }

    @Transactional
    public ApprovalDtos.ApprovalSummary create(ApprovalDtos.CreateApprovalRequest request, SecurityUser actor, String ipAddress) {
        Investigation investigation = investigationRepository.findById(request.investigationId())
                .filter(candidate -> candidate.getIncident().getOrganizationId()
                        .equals(tenantContext.requireOrganizationId()))
                .orElseThrow(() -> ApiException.notFound("INVESTIGATION_NOT_FOUND",
                        "Investigation " + request.investigationId() + " was not found"));

        if (!investigation.getRecommendations().stream()
                .anyMatch(recommendation -> recommendation.getActionKey().equals(request.actionKey()))) {
            throw ApiException.badRequest("ACTION_NOT_RECOMMENDED",
                    "The requested action is not part of this investigation's recommendations");
        }

        ActionCatalog.RemediationAction action = actionCatalog.require(request.actionKey());

        boolean duplicate = approvalRepository.existsByInvestigation_IdAndActionKeyAndStatusIn(
                investigation.getId(),
                action.key(),
                List.of(ApprovalStatus.PENDING, ApprovalStatus.APPROVED));
        if (duplicate) {
            throw ApiException.conflict("APPROVAL_ALREADY_EXISTS",
                    "An active approval request already exists for this action");
        }

        User requester = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        ApprovalRequest approval = new ApprovalRequest();
        approval.setInvestigation(investigation);
        approval.setIncident(investigation.getIncident());
        approval.setRequestedBy(requester);
        approval.setActionKey(action.key());
        approval.setActionLabel(action.label());
        approval.setRiskLevel(action.riskLevel());
        approval.setParameters(writeParameters(Map.of(
                "serviceId", investigation.getIncident().getService().getId(),
                "serviceName", investigation.getIncident().getService().getName(),
                "incidentId", investigation.getIncident().getId(),
                "investigationId", investigation.getId(),
                "mode", "SIMULATED",
                "justification", request.justification() == null ? "" : request.justification())));
        approval.setStatus(ApprovalStatus.PENDING);
        approval.setRequestedAt(Instant.now());
        approval.setExpiresAt(Instant.now().plus(APPROVAL_WINDOW_HOURS, ChronoUnit.HOURS));

        ApprovalRequest saved = approvalRepository.save(approval);

        auditService.record(actor.id(), actor.email(), "APPROVAL_REQUESTED", "APPROVAL",
                String.valueOf(saved.getId()), AuditOutcome.SUCCESS,
                action.key() + " requested for " + saved.getIncident().getReference(), ipAddress);

        return approvalMapper.toSummary(saved);
    }

    @Transactional
    public ApprovalDtos.ApprovalDetail approve(Long approvalId, ApprovalDtos.ApproveRequest request, SecurityUser actor, String ipAddress) {
        ApprovalRequest approval = requireApproval(approvalId);
        requireIndependentApprover(approval, actor);

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw ApiException.conflict("APPROVAL_NOT_PENDING",
                    "Only pending approvals can be approved. Current status: " + approval.getStatus());
        }
        if (approval.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.conflict("APPROVAL_EXPIRED", "This approval request has expired");
        }
        if (approval.getRiskLevel() == RiskLevel.HIGH && actor.role() != Role.ADMIN) {
            throw ApiException.forbidden("ADMIN_APPROVAL_REQUIRED",
                    "High risk actions require an administrator approval");
        }
        if (!actionCatalog.contains(approval.getActionKey())) {
            throw ApiException.badRequest("UNKNOWN_ACTION",
                    "The requested action is no longer in the allowlisted catalog");
        }

        User reviewer = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        approval.setStatus(ApprovalStatus.APPROVED);
        approval.setReviewedBy(reviewer);
        approval.setDecidedAt(Instant.now());
        approval.setDecisionReason(request == null || request.note() == null || request.note().isBlank()
                ? "Approved"
                : request.note().trim());
        approvalRepository.save(approval);

        auditService.record(actor.id(), actor.email(), "APPROVAL_APPROVED", "APPROVAL",
                String.valueOf(approvalId), AuditOutcome.SUCCESS,
                approval.getActionKey() + " approved for " + approval.getIncident().getReference(), ipAddress);

        executionService.executeApproved(approval, actor, ipAddress);
        return buildDetail(approval);
    }

    @Transactional
    public ApprovalDtos.ApprovalDetail reject(Long approvalId, ApprovalDtos.RejectRequest request, SecurityUser actor, String ipAddress) {
        ApprovalRequest approval = requireApproval(approvalId);
        requireIndependentApprover(approval, actor);

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw ApiException.conflict("APPROVAL_NOT_PENDING",
                    "Only pending approvals can be rejected. Current status: " + approval.getStatus());
        }

        User reviewer = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        approval.setStatus(ApprovalStatus.REJECTED);
        approval.setReviewedBy(reviewer);
        approval.setDecidedAt(Instant.now());
        approval.setDecisionReason(request.reason().trim());
        approvalRepository.save(approval);

        auditService.record(actor.id(), actor.email(), "APPROVAL_REJECTED", "APPROVAL",
                String.valueOf(approvalId), AuditOutcome.SUCCESS,
                "Rejected: " + request.reason().trim(), ipAddress);

        return buildDetail(approval);
    }

    private void requireIndependentApprover(ApprovalRequest approval, SecurityUser actor) {
        if (!InvestigationService.approverRoles().contains(actor.role())) {
            throw ApiException.forbidden("NOT_AN_APPROVER", "Your role cannot decide approvals");
        }
        if (approval.getRequestedBy().getId().equals(actor.id())) {
            auditService.record(actor.id(), actor.email(), "APPROVAL_SELF_DECISION_BLOCKED", "APPROVAL",
                    String.valueOf(approval.getId()), AuditOutcome.DENIED,
                    "Attempted to decide their own approval request", null);
            throw ApiException.forbidden("SELF_APPROVAL_FORBIDDEN",
                    "You cannot approve or reject your own request");
        }
    }

    private ApprovalRequest requireApproval(Long approvalId) {
        Long organizationId = tenantContext.requireOrganizationId();
        return approvalRepository.findById(approvalId)
                .filter(approval -> approval.getIncident().getOrganizationId().equals(organizationId))
                .orElseThrow(() -> ApiException.notFound("APPROVAL_NOT_FOUND",
                        "Approval " + approvalId + " was not found"));
    }

    private String writeParameters(Map<String, Object> parameters) {
        try {
            return objectMapper.writeValueAsString(parameters);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to serialise approval parameters", exception);
        }
    }

    private Map<String, Object> parseParameters(String parameters) {
        if (parameters == null || parameters.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(parameters, new TypeReference<>() {
            });
        } catch (Exception exception) {
            return Map.of();
        }
    }
}
