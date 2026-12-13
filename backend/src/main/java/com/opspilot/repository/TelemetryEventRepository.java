package com.opspilot.repository;

import com.opspilot.domain.TelemetryEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TelemetryEventRepository
        extends JpaRepository<TelemetryEvent, Long>, JpaSpecificationExecutor<TelemetryEvent> {

    List<TelemetryEvent> findTop10ByOrganization_IdOrderByOccurredAtDesc(Long organizationId);

    long countByOrganization_IdAndOccurredAtAfter(Long organizationId, Instant after);

    long countByService_IdAndOccurredAtAfter(Long serviceId, Instant after);

    Optional<TelemetryEvent> findByService_IdAndDedupeKey(Long serviceId, String dedupeKey);

    List<TelemetryEvent> findByIncident_IdOrderByOccurredAtDesc(Long incidentId, Pageable pageable);

    /** Most recent span event already attached to an incident for this service and trace. */
    Optional<TelemetryEvent> findFirstByService_IdAndTraceIdAndIncidentIsNotNullOrderByOccurredAtDesc(
            Long serviceId, String traceId);
}
