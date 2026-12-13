package com.opspilot.repository;

import com.opspilot.domain.InvestigationRecommendation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InvestigationRecommendationRepository extends JpaRepository<InvestigationRecommendation, Long> {

    List<InvestigationRecommendation> findByInvestigation_IdOrderByRankOrderAsc(Long investigationId);

    boolean existsByInvestigation_IdAndActionKey(Long investigationId, String actionKey);
}
