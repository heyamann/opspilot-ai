package com.opspilot.service;

import com.opspilot.api.dto.ExecutionDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ActionExecution;
import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.ExecutionStatus;
import com.opspilot.investigation.ActionCatalog;
import com.opspilot.repository.ActionExecutionRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.SecurityUser;
import com.opspilot.security.TenantContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class ExecutionService {

    private final ActionExecutionRepository executionRepository;
    private final UserRepository userRepository;
    private final ActionCatalog actionCatalog;
    private final AuditService auditService;
    private final TenantContext tenantContext;

    public ExecutionService(
            ActionExecutionRepository executionRepository,
            UserRepository userRepository,
            ActionCatalog actionCatalog,
            AuditService auditService,
            TenantContext tenantContext) {
        this.executionRepository = executionRepository;
        this.userRepository = userRepository;
        this.actionCatalog = actionCatalog;
        this.auditService = auditService;
        this.tenantContext = tenantContext;
    }

    /**
     * Executes an approved action as a simulation. This method is intentionally not
     * reachable from a public endpoint without an APPROVED approval record, and the
     * action key must exist in the allowlisted catalog.
     */
    @Transactional
    public ActionExecution executeApproved(ApprovalRequest approval, SecurityUser actor, String ipAddress) {
        if (approval.getStatus() != ApprovalStatus.APPROVED) {
            throw ApiException.conflict("APPROVAL_NOT_APPROVED",
                    "Only approved requests can execute. Current status: " + approval.getStatus());
        }
        if (approval.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.conflict("APPROVAL_EXPIRED", "Expired approvals cannot execute");
        }
        if (executionRepository.existsByApprovalRequest_Id(approval.getId())) {
            throw ApiException.conflict("EXECUTION_ALREADY_EXISTS",
                    "This approval has already produced an execution record");
        }

        ActionCatalog.RemediationAction action = actionCatalog.require(approval.getActionKey());
        User executor = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        Instant startedAt = Instant.now();
        long startedNanos = System.nanoTime();

        ActionExecution execution = new ActionExecution();
        execution.setApprovalRequest(approval);
        execution.setActionKey(action.key());
        execution.setExecutedBy(executor);
        execution.setStartedAt(startedAt);
        execution.setStatus(ExecutionStatus.SUCCEEDED);
        execution.setOutcome(action.simulatedEffect()
                + " This is a controlled simulation: no production infrastructure was modified.");
        execution.setCompletedAt(Instant.now());
        execution.setDurationMs(Math.max(1, (System.nanoTime() - startedNanos) / 1_000_000));

        ActionExecution saved;
        try {
            // Flush inside the transaction so the unique constraint on
            // approval_request_id is enforced here. Two approvers racing on the same
            // request both see PENDING, but only one execution row can ever exist.
            saved = executionRepository.saveAndFlush(execution);
        } catch (DataIntegrityViolationException exception) {
            throw ApiException.conflict("EXECUTION_ALREADY_EXISTS",
                    "This approval has already produced an execution record");
        }

        auditService.record(actor.id(), actor.email(), "ACTION_EXECUTED", "EXECUTION",
                String.valueOf(saved.getId()), AuditOutcome.SUCCESS,
                action.key() + " for approval " + approval.getId() + " (simulated)", ipAddress);
        return saved;
    }

    @Transactional(readOnly = true)
    public PageResponse<ExecutionDtos.ExecutionSummary> list(Pageable pageable) {
        Page<ActionExecution> page = executionRepository
                .findByApprovalRequest_Incident_Organization_IdOrderByStartedAtDesc(
                        tenantContext.requireOrganizationId(), pageable);
        return PageResponse.from(page, ExecutionDtos.ExecutionSummary::from);
    }

    @Transactional(readOnly = true)
    public ExecutionDtos.ExecutionSummary get(Long executionId) {
        ActionExecution execution = executionRepository
                .findByIdAndApprovalRequest_Incident_Organization_Id(
                        executionId, tenantContext.requireOrganizationId())
                .orElseThrow(() -> ApiException.notFound("EXECUTION_NOT_FOUND",
                        "Execution " + executionId + " was not found"));
        return ExecutionDtos.ExecutionSummary.from(execution);
    }
}
