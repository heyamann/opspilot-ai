package com.opspilot.repository;

import com.opspilot.domain.InvestigationEvidence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InvestigationEvidenceRepository extends JpaRepository<InvestigationEvidence, Long> {

    List<InvestigationEvidence> findByInvestigation_IdOrderByWeightDesc(Long investigationId);

    List<InvestigationEvidence> findByInvestigation_Incident_IdOrderByWeightDescCreatedAtDesc(Long incidentId);
}
