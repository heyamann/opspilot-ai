package com.opspilot.repository;

import com.opspilot.domain.ActionExecution;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface ActionExecutionRepository extends JpaRepository<ActionExecution, Long>, JpaSpecificationExecutor<ActionExecution> {

    Optional<ActionExecution> findByApprovalRequest_Id(Long approvalRequestId);

    boolean existsByApprovalRequest_Id(Long approvalRequestId);

    Page<ActionExecution> findAllByOrderByStartedAtDesc(Pageable pageable);

    Page<ActionExecution> findByApprovalRequest_Incident_Organization_IdOrderByStartedAtDesc(
            Long organizationId, Pageable pageable);

    Optional<ActionExecution> findByIdAndApprovalRequest_Incident_Organization_Id(
            Long id, Long organizationId);
}
