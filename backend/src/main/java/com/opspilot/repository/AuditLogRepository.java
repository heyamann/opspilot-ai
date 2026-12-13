package com.opspilot.repository;

import com.opspilot.domain.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    List<AuditLog> findTop8ByOrderByCreatedAtDesc();

    List<AuditLog> findTop8ByOrganizationIdOrderByCreatedAtDesc(Long organizationId);

    List<AuditLog> findByEntityTypeAndEntityIdOrderByCreatedAtAsc(String entityType, String entityId);

    List<AuditLog> findByOrganizationIdAndEntityTypeAndEntityIdOrderByCreatedAtAsc(
            Long organizationId, String entityType, String entityId);

    Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
