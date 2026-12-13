package com.opspilot.api.dto;

import com.opspilot.domain.ActionExecution;
import com.opspilot.domain.enums.ExecutionStatus;

import java.time.Instant;

public final class ExecutionDtos {

    private ExecutionDtos() {
    }

    public record ExecutionSummary(
            Long id,
            Long approvalId,
            String incidentReference,
            String actionKey,
            String actionLabel,
            ExecutionStatus status,
            String outcome,
            String executedBy,
            Instant startedAt,
            Instant completedAt,
            Long durationMs) {

        public static ExecutionSummary from(ActionExecution execution) {
            return new ExecutionSummary(
                    execution.getId(),
                    execution.getApprovalRequest().getId(),
                    execution.getApprovalRequest().getIncident().getReference(),
                    execution.getActionKey(),
                    execution.getApprovalRequest().getActionLabel(),
                    execution.getStatus(),
                    execution.getOutcome(),
                    execution.getExecutedBy().getFullName(),
                    execution.getStartedAt(),
                    execution.getCompletedAt(),
                    execution.getDurationMs());
        }
    }
}
