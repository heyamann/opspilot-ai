package com.opspilot.api.dto;

import com.opspilot.domain.Investigation;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.EvidenceType;
import com.opspilot.domain.enums.InvestigationStatus;
import com.opspilot.domain.enums.RiskLevel;

import java.time.Instant;
import java.util.List;

public final class InvestigationDtos {

    private InvestigationDtos() {
    }

    public record EvidenceView(
            Long id,
            EvidenceType type,
            String source,
            String description,
            int weight,
            String referenceId) {
    }

    /**
     * One unique evidence fact across every investigation run for an incident.
     * Repeated runs observing the same fact are collapsed into a single row and
     * counted, so the incident view never inflates the evidence volume.
     */
    public record IncidentEvidenceView(
            Long id,
            Long investigationId,
            String ruleKey,
            EvidenceType type,
            String source,
            String description,
            int weight,
            int hypothesisConfidence,
            String referenceId,
            Instant observedAt,
            int occurrenceCount) {
    }

    public record HypothesisView(
            String ruleKey,
            String title,
            String explanation,
            int confidence,
            List<EvidenceView> evidence) {
    }

    public record RecommendationView(
            String actionKey,
            String actionLabel,
            RiskLevel riskLevel,
            String rationale,
            Long approvalId,
            ApprovalStatus approvalStatus) {
    }

    public record InvestigationSummary(
            Long id,
            Long incidentId,
            String incidentReference,
            String incidentTitle,
            InvestigationStatus status,
            String engine,
            int confidence,
            String summary,
            String initiatedBy,
            Instant startedAt,
            Instant completedAt,
            Long durationMs,
            Instant createdAt) {

        public static InvestigationSummary from(Investigation investigation) {
            return new InvestigationSummary(
                    investigation.getId(),
                    investigation.getIncident().getId(),
                    investigation.getIncident().getReference(),
                    investigation.getIncident().getTitle(),
                    investigation.getStatus(),
                    investigation.getEngine(),
                    investigation.getConfidence(),
                    investigation.getSummary(),
                    investigation.getInitiatedBy().getFullName(),
                    investigation.getStartedAt(),
                    investigation.getCompletedAt(),
                    investigation.getDurationMs(),
                    investigation.getCreatedAt());
        }
    }

    public record InvestigationDetail(
            InvestigationSummary investigation,
            List<HypothesisView> hypotheses,
            List<RecommendationView> recommendations,
            List<ApprovalDtos.ApprovalSummary> approvals) {
    }
}
