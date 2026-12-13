package com.opspilot.repository;

import com.opspilot.domain.IncidentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IncidentEventRepository extends JpaRepository<IncidentEvent, Long> {

    List<IncidentEvent> findByIncident_IdOrderByOccurredAtAsc(Long incidentId);

    long countByIncident_Id(Long incidentId);
}
