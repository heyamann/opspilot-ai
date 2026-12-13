package com.opspilot.api.dto;

import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.ExecutionStatus;
import com.opspilot.domain.enums.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ApprovalDtos {

    private ApprovalDtos() {
    }

    public record ApprovalSummary(
            Long id,
            Long incidentId,
            String incidentReference,
            Long investigationId,
            String actionKey,
            String actionLabel,
            RiskLevel riskLevel,
            ApprovalStatus status,
            Long requestedById,
            String requestedBy,
            Instant requestedAt,
            Instant expiresAt,
            Long reviewedById,
            String reviewedBy,
            Instant decidedAt,
            String decisionReason,
            Long executionId,
            ExecutionStatus executionStatus) {

        public static ApprovalSummary from(
                ApprovalRequest approval,
                Long executionId,
                ExecutionStatus executionStatus) {
            return new ApprovalSummary(
                    approval.getId(),
                    approval.getIncident().getId(),
                    approval.getIncident().getReference(),
                    approval.getInvestigation().getId(),
                    approval.getActionKey(),
                    approval.getActionLabel(),
                    approval.getRiskLevel(),
                    approval.getStatus(),
                    approval.getRequestedBy().getId(),
                    approval.getRequestedBy().getFullName(),
                    approval.getRequestedAt(),
                    approval.getExpiresAt(),
                    approval.getReviewedBy() == null ? null : approval.getReviewedBy().getId(),
                    approval.getReviewedBy() == null ? null : approval.getReviewedBy().getFullName(),
                    approval.getDecidedAt(),
                    approval.getDecisionReason(),
                    executionId,
                    executionStatus);
        }
    }

    public record ApprovalDetail(
            ApprovalSummary approval,
            Map<String, Object> parameters,
            Integer investigationConfidence,
            List<ExecutionDtos.ExecutionSummary> executions) {
    }

    public record CreateApprovalRequest(
            @NotNull Long investigationId,
            @NotBlank @Size(max = 60) String actionKey,
            @Size(max = 1000) String justification) {
    }

    public record ApproveRequest(@Size(max = 500) String note) {
    }

    public record RejectRequest(
            @NotBlank @Size(min = 5, max = 500) String reason) {
    }
}
