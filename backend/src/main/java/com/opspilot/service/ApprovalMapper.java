package com.opspilot.service;

import com.opspilot.api.dto.ApprovalDtos;
import com.opspilot.api.dto.ExecutionDtos;
import com.opspilot.domain.ActionExecution;
import com.opspilot.domain.ApprovalRequest;
import com.opspilot.repository.ActionExecutionRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ApprovalMapper {

    private final ActionExecutionRepository executionRepository;

    public ApprovalMapper(ActionExecutionRepository executionRepository) {
        this.executionRepository = executionRepository;
    }

    public ApprovalDtos.ApprovalSummary toSummary(ApprovalRequest approval) {
        ActionExecution execution = executionRepository.findByApprovalRequest_Id(approval.getId()).orElse(null);
        return ApprovalDtos.ApprovalSummary.from(
                approval,
                execution == null ? null : execution.getId(),
                execution == null ? null : execution.getStatus());
    }

    public List<ExecutionDtos.ExecutionSummary> executions(ApprovalRequest approval) {
        return executionRepository.findByApprovalRequest_Id(approval.getId()).stream()
                .map(ExecutionDtos.ExecutionSummary::from)
                .toList();
    }
}
