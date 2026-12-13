package com.opspilot.repository;

import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.enums.ApprovalStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, Long>, JpaSpecificationExecutor<ApprovalRequest> {

    Page<ApprovalRequest> findAllByOrderByRequestedAtDesc(Pageable pageable);

    Page<ApprovalRequest> findByStatusOrderByRequestedAtDesc(ApprovalStatus status, Pageable pageable);

    List<ApprovalRequest> findByInvestigation_IdOrderByRequestedAtDesc(Long investigationId);

    List<ApprovalRequest> findByStatusAndExpiresAtBefore(ApprovalStatus status, Instant cutoff);

    boolean existsByInvestigation_IdAndActionKeyAndStatusIn(
            Long investigationId, String actionKey, Collection<ApprovalStatus> statuses);

    long countByStatus(ApprovalStatus status);

    long countByStatusAndIncident_Organization_Id(ApprovalStatus status, Long organizationId);
}
