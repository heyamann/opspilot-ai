package com.opspilot.repository;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.enums.LogSeverity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ApplicationLogRepository extends JpaRepository<ApplicationLog, Long>, JpaSpecificationExecutor<ApplicationLog> {

    List<ApplicationLog> findTop5ByService_IdOrderByOccurredAtDesc(Long serviceId);

    List<ApplicationLog> findTop8ByOrganization_IdOrderByOccurredAtDesc(Long organizationId);

    List<ApplicationLog> findByService_IdAndOccurredAtAfterOrderByOccurredAtDesc(
            Long serviceId, Instant after, Pageable pageable);

    List<ApplicationLog> findTop50ByIncident_IdOrderByOccurredAtDesc(Long incidentId);

    long countByService_IdAndOccurredAtAfter(Long serviceId, Instant after);

    long countByService_IdAndOccurredAtAfterAndSeverityIn(
            Long serviceId, Instant after, Collection<LogSeverity> severities);

    long countByOccurredAtAfter(Instant after);

    long countByOrganization_IdAndOccurredAtAfter(Long organizationId, Instant after);

    /** Most recent log already attached to an incident for this service and trace. */
    Optional<ApplicationLog> findFirstByService_IdAndTraceIdAndIncidentIsNotNullOrderByOccurredAtDesc(
            Long serviceId, String traceId);
}
