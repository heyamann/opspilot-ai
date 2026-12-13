package com.opspilot.repository;

import com.opspilot.domain.Incident;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IncidentRepository extends JpaRepository<Incident, Long>, JpaSpecificationExecutor<Incident> {

    Optional<Incident> findByReference(String reference);

    boolean existsByReference(String reference);

    Optional<Incident> findByIdAndOrganization_Id(Long id, Long organizationId);

    List<Incident> findByStatusAndResolvedAtIsNotNull(IncidentStatus status);

    List<Incident> findByStatusAndResolvedAtAfter(IncidentStatus status, Instant after);

    List<Incident> findByCreatedAtAfter(Instant after);

    List<Incident> findByStatusInAndCreatedAtAfter(Collection<IncidentStatus> statuses, Instant after);

    long countByStatus(IncidentStatus status);

    long countByStatusIn(Collection<IncidentStatus> statuses);

    long countByStatusAndSeverity(IncidentStatus status, IncidentSeverity severity);

    long countByStatusAndSeverityIn(IncidentStatus status, Collection<IncidentSeverity> severities);

    long countByStatusInAndSeverityIn(Collection<IncidentStatus> statuses, Collection<IncidentSeverity> severities);

    long countByOrganization_IdAndStatusIn(Long organizationId, Collection<IncidentStatus> statuses);

    long countByOrganization_IdAndStatusInAndSeverityIn(
            Long organizationId, Collection<IncidentStatus> statuses, Collection<IncidentSeverity> severities);

    long countByOrganization_IdAndStatus(Long organizationId, IncidentStatus status);

    List<Incident> findByOrganization_IdAndStatusInAndCreatedAtAfter(
            Long organizationId, Collection<IncidentStatus> statuses, Instant after);

    List<Incident> findByOrganization_IdAndCreatedAtAfter(Long organizationId, Instant after);

    List<Incident> findByOrganization_IdAndStatusAndResolvedAtAfter(
            Long organizationId, IncidentStatus status, Instant after);

    List<Incident> findByOrganization_IdAndStatusAndResolvedAtIsNotNull(
            Long organizationId, IncidentStatus status);

    List<Incident> findTop8ByOrganization_IdOrderByCreatedAtDesc(Long organizationId);

    long countByService_IdAndStatus(Long serviceId, IncidentStatus status);

    long countByService_IdAndStatusNot(Long serviceId, IncidentStatus status);

    long countByService_IdAndStatusIn(Long serviceId, Collection<IncidentStatus> statuses);

    List<Incident> findTop5ByService_IdOrderByCreatedAtDesc(Long serviceId);

    List<Incident> findByService_IdAndStatusInAndCreatedAtAfterOrderByCreatedAtDesc(
            Long serviceId, Collection<IncidentStatus> statuses, Instant after, Pageable pageable);

    List<Incident> findByService_IdAndCreatedAtAfterOrderByCreatedAtDesc(
            Long serviceId, Instant after, Pageable pageable);

    List<Incident> findByCreatedAtAfterOrderByCreatedAtDesc(Instant after, Pageable pageable);

    Optional<Incident> findFirstByService_IdAndFingerprintAndStatusInOrderByCreatedAtDesc(
            Long serviceId, String fingerprint, Collection<IncidentStatus> statuses);
}
