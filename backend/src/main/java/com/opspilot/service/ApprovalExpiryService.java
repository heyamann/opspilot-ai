package com.opspilot.service;

import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.repository.ApprovalRequestRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class ApprovalExpiryService {

    private final ApprovalRequestRepository approvalRepository;
    private final AuditService auditService;

    public ApprovalExpiryService(ApprovalRequestRepository approvalRepository, AuditService auditService) {
        this.approvalRepository = approvalRepository;
        this.auditService = auditService;
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void expireDue() {
        List<ApprovalRequest> due = approvalRepository
                .findByStatusAndExpiresAtBefore(ApprovalStatus.PENDING, Instant.now());
        for (ApprovalRequest approval : due) {
            approval.setStatus(ApprovalStatus.EXPIRED);
            approval.setDecidedAt(Instant.now());
            approval.setDecisionReason("Expired automatically after the approval window");
            approvalRepository.save(approval);
            auditService.record(null, "system", "APPROVAL_EXPIRED", "APPROVAL",
                    String.valueOf(approval.getId()), AuditOutcome.SUCCESS,
                    "Approval expired without a decision", null);
        }
    }
}
