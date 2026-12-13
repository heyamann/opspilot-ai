package com.opspilot.repository;

import com.opspilot.domain.Investigation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface InvestigationRepository extends JpaRepository<Investigation, Long> {

    Page<Investigation> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<Investigation> findByIncident_Organization_IdOrderByCreatedAtDesc(Long organizationId, Pageable pageable);

    Page<Investigation> findByIncident_IdOrderByCreatedAtDesc(Long incidentId, Pageable pageable);

    List<Investigation> findByIncident_IdOrderByCreatedAtDesc(Long incidentId);

    Optional<Investigation> findFirstByIncident_IdOrderByCreatedAtDesc(Long incidentId);

    long countByIncident_Id(Long incidentId);

    long countByCreatedAtAfter(Instant after);

    long countByIncident_Organization_IdAndCreatedAtAfter(Long organizationId, Instant after);
}
