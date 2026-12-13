package com.opspilot.repository;

import com.opspilot.domain.IncidentComment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IncidentCommentRepository extends JpaRepository<IncidentComment, Long> {

    List<IncidentComment> findByIncident_IdOrderByCreatedAtAsc(Long incidentId);

    long countByIncident_Id(Long incidentId);
}
