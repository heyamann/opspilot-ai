package com.opspilot.repository;

import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.enums.HealthStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ServiceRepository extends JpaRepository<MonitoredService, Long>, JpaSpecificationExecutor<MonitoredService> {

    Optional<MonitoredService> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCase(String name);

    Optional<MonitoredService> findByIdAndOrganization_Id(Long id, Long organizationId);

    boolean existsByOrganization_IdAndNameIgnoreCase(Long organizationId, String name);

    List<MonitoredService> findByArchivedFalseOrderByNameAsc();

    List<MonitoredService> findByOrganization_IdAndArchivedFalseOrderByNameAsc(Long organizationId);

    long countByArchivedFalse();

    long countByOrganization_IdAndArchivedFalse(Long organizationId);

    long countByHealthStatusAndArchivedFalse(HealthStatus healthStatus);

    long countByOrganization_IdAndHealthStatusAndArchivedFalse(Long organizationId, HealthStatus healthStatus);

    long countByArchivedFalseAndHealthStatusIn(java.util.Collection<HealthStatus> statuses);

    long countByOrganization_IdAndArchivedFalseAndLastTelemetryAtIsNotNull(Long organizationId);

    long countByOrganization_IdAndArchivedFalseAndLastTelemetryAtAfter(Long organizationId, Instant after);
}
