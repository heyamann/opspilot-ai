package com.opspilot.service;

import com.opspilot.api.dto.InvestigationDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.Incident;
import com.opspilot.domain.Investigation;
import com.opspilot.domain.InvestigationEvidence;
import com.opspilot.domain.InvestigationRecommendation;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.EvidenceType;
import com.opspilot.domain.enums.InvestigationStatus;
import com.opspilot.domain.enums.RiskLevel;
import com.opspilot.domain.enums.Role;
import com.opspilot.investigation.ActionCatalog;
import com.opspilot.investigation.DiagnosisRuleCatalog;
import com.opspilot.investigation.DiagnosticRule;
import com.opspilot.investigation.EvidenceDraft;
import com.opspilot.investigation.InvestigationContext;
import com.opspilot.investigation.InvestigationDataLoader;
import com.opspilot.investigation.InvestigationEngine;
import com.opspilot.investigation.InvestigationResult;
import com.opspilot.investigation.RuleFinding;
import com.opspilot.repository.ApprovalRequestRepository;
import com.opspilot.repository.InvestigationEvidenceRepository;
import com.opspilot.repository.InvestigationRecommendationRepository;
import com.opspilot.repository.InvestigationRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.SecurityUser;
import com.opspilot.security.TenantContext;
import com.opspilot.telemetry.Telemetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class InvestigationService {

    private static final Logger log = LoggerFactory.getLogger(InvestigationService.class);
    private static final int MAX_RECOMMENDATIONS = 6;

    private final InvestigationRepository investigationRepository;
    private final InvestigationEvidenceRepository evidenceRepository;
    private final InvestigationRecommendationRepository recommendationRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final UserRepository userRepository;
    private final IncidentService incidentService;
    private final InvestigationDataLoader dataLoader;
    private final InvestigationEngine investigationEngine;
    private final DiagnosisRuleCatalog ruleCatalog;
    private final ActionCatalog actionCatalog;
    private final ApprovalMapper approvalMapper;
    private final AuditService auditService;
    private final Telemetry telemetry;
    private final TenantContext tenantContext;

    public InvestigationService(
            InvestigationRepository investigationRepository,
            InvestigationEvidenceRepository evidenceRepository,
            InvestigationRecommendationRepository recommendationRepository,
            ApprovalRequestRepository approvalRepository,
            UserRepository userRepository,
            IncidentService incidentService,
            InvestigationDataLoader dataLoader,
            InvestigationEngine investigationEngine,
            DiagnosisRuleCatalog ruleCatalog,
            ActionCatalog actionCatalog,
            ApprovalMapper approvalMapper,
            AuditService auditService,
            Telemetry telemetry,
            TenantContext tenantContext) {
        this.investigationRepository = investigationRepository;
        this.evidenceRepository = evidenceRepository;
        this.recommendationRepository = recommendationRepository;
        this.approvalRepository = approvalRepository;
        this.userRepository = userRepository;
        this.incidentService = incidentService;
        this.dataLoader = dataLoader;
        this.investigationEngine = investigationEngine;
        this.ruleCatalog = ruleCatalog;
        this.actionCatalog = actionCatalog;
        this.approvalMapper = approvalMapper;
        this.auditService = auditService;
        this.telemetry = telemetry;
        this.tenantContext = tenantContext;
    }

    @Transactional(readOnly = true)
    public PageResponse<InvestigationDtos.InvestigationSummary> list(Long incidentId, Pageable pageable) {
        Long organizationId = tenantContext.requireOrganizationId();
        Page<Investigation> page = incidentId == null
                ? investigationRepository.findByIncident_Organization_IdOrderByCreatedAtDesc(organizationId, pageable)
                : investigationRepository.findByIncident_IdOrderByCreatedAtDesc(
                        incidentService.requireIncident(incidentId).getId(), pageable);
        return PageResponse.from(page, InvestigationDtos.InvestigationSummary::from);
    }

    @Transactional(readOnly = true)
    public List<InvestigationDtos.IncidentEvidenceView> evidenceForIncident(Long incidentId) {
        incidentService.requireIncident(incidentId);

        // Newest observations first, so the first row seen for a fact is the most
        // recent one. Repeated runs cite the same stored log/metric/trace row; the
        // fact is shown once and the run count is reported alongside it.
        List<InvestigationEvidence> rows =
                evidenceRepository.findByInvestigation_Incident_IdOrderByWeightDescCreatedAtDesc(incidentId);
        Map<String, InvestigationEvidence> latestByFact = new java.util.LinkedHashMap<>();
        Map<String, Integer> occurrences = new java.util.HashMap<>();
        for (InvestigationEvidence item : rows) {
            // A reference id names the stored row (log/metric) when one exists; log
            // patterns often have no reference, so the source and description are
            // the stable identity of the observed fact.
            String factKey = String.join("|",
                    String.valueOf(item.getRuleKey()),
                    String.valueOf(item.getEvidenceType()),
                    String.valueOf(item.getSource()),
                    item.getReferenceId() != null
                            ? "ref:" + item.getReferenceId()
                            : "desc:" + item.getDescription());
            occurrences.merge(factKey, 1, Integer::sum);
            latestByFact.putIfAbsent(factKey, item);
        }
        return latestByFact.entrySet().stream()
                .map(entry -> {
                    InvestigationEvidence item = entry.getValue();
                    return new InvestigationDtos.IncidentEvidenceView(
                            item.getId(),
                            item.getInvestigation().getId(),
                            item.getRuleKey(),
                            item.getEvidenceType(),
                            item.getSource(),
                            item.getDescription(),
                            item.getWeight(),
                            item.getHypothesisConfidence() == null ? 0 : item.getHypothesisConfidence(),
                            item.getReferenceId(),
                            item.getCreatedAt(),
                            occurrences.get(entry.getKey()));
                })
                .toList();
    }

    @Transactional
    public InvestigationDtos.InvestigationDetail investigate(Long incidentId, SecurityUser actor, String ipAddress) {
        Incident incident = incidentService.requireIncident(incidentId);
        User initiatedBy = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        InvestigationContext context = dataLoader.load(incident);
        Investigation investigation = new Investigation();
        investigation.setIncident(incident);
        investigation.setInitiatedBy(initiatedBy);
        investigation.setEngine(investigationEngine.key());
        investigation.setStartedAt(Instant.now());

        long startedNanos = System.nanoTime();
        try {
            InvestigationResult result = investigationEngine.investigate(context);
            long durationMs = Math.max(1, (System.nanoTime() - startedNanos) / 1_000_000);
            persistSuccessful(investigation, result, durationMs);
            Investigation saved = investigationRepository.save(investigation);
            telemetry.recordInvestigation(durationMs, saved.getConfidence());

            auditService.record(actor.id(), actor.email(), "INVESTIGATION_COMPLETED", "INVESTIGATION",
                    String.valueOf(saved.getId()), AuditOutcome.SUCCESS,
                    saved.getConfidence() + "% confidence across " + saved.getRecommendations().size()
                            + " recommendation(s) in " + durationMs + " ms", ipAddress);
            return get(saved.getId());
        } catch (RuntimeException exception) {
            log.error("Investigation engine failed for incident {}", incidentId, exception);
            long durationMs = Math.max(1, (System.nanoTime() - startedNanos) / 1_000_000);
            investigation.setStatus(InvestigationStatus.FAILED);
            investigation.setConfidence(0);
            investigation.setSummary("The investigation engine failed before producing a result. "
                    + "No hypothesis or recommendation is available for this run.");
            investigation.setCompletedAt(Instant.now());
            investigation.setDurationMs(durationMs);
            Investigation saved = investigationRepository.save(investigation);
            telemetry.recordInvestigationFailure();

            auditService.record(actor.id(), actor.email(), "INVESTIGATION_FAILED", "INVESTIGATION",
                    String.valueOf(saved.getId()), AuditOutcome.FAILURE, "Engine error", ipAddress);
            return get(saved.getId());
        }
    }

    @Transactional(readOnly = true)
    public InvestigationDtos.InvestigationDetail get(Long investigationId) {
        Long organizationId = tenantContext.requireOrganizationId();
        Investigation investigation = investigationRepository.findById(investigationId)
                .filter(candidate -> candidate.getIncident().getOrganizationId().equals(organizationId))
                .orElseThrow(() -> ApiException.notFound("INVESTIGATION_NOT_FOUND",
                        "Investigation " + investigationId + " was not found"));

        List<InvestigationEvidence> evidence =
                evidenceRepository.findByInvestigation_IdOrderByWeightDesc(investigationId);

        Map<String, List<InvestigationEvidence>> grouped = new LinkedHashMap<>();
        for (InvestigationEvidence item : evidence) {
            grouped.computeIfAbsent(item.getRuleKey(), ignored -> new ArrayList<>()).add(item);
        }

        List<InvestigationDtos.HypothesisView> hypotheses = grouped.entrySet().stream()
                .map(entry -> {
                    DiagnosticRule rule = ruleCatalog.find(entry.getKey()).orElse(null);
                    int confidence = entry.getValue().stream()
                            .mapToInt(item -> item.getHypothesisConfidence() == null ? 40 : item.getHypothesisConfidence())
                            .max()
                            .orElse(40);
                    List<InvestigationDtos.EvidenceView> views = entry.getValue().stream()
                            .map(item -> new InvestigationDtos.EvidenceView(
                                    item.getId(),
                                    item.getEvidenceType(),
                                    item.getSource(),
                                    item.getDescription(),
                                    item.getWeight(),
                                    item.getReferenceId()))
                            .toList();
                    return new InvestigationDtos.HypothesisView(
                            entry.getKey(),
                            rule == null ? entry.getKey() : rule.title(),
                            rule == null ? "" : rule.explanation(),
                            confidence,
                            views);
                })
                .sorted(Comparator.comparingInt(InvestigationDtos.HypothesisView::confidence).reversed())
                .toList();

        List<com.opspilot.domain.ApprovalRequest> approvals =
                approvalRepository.findByInvestigation_IdOrderByRequestedAtDesc(investigationId);
        Map<String, Long> approvalIds = new LinkedHashMap<>();
        Map<String, ApprovalStatus> approvalStatuses = new LinkedHashMap<>();
        for (var approval : approvals) {
            approvalIds.putIfAbsent(approval.getActionKey(), approval.getId());
            approvalStatuses.putIfAbsent(approval.getActionKey(), approval.getStatus());
        }

        List<InvestigationDtos.RecommendationView> recommendations =
                recommendationRepository.findByInvestigation_IdOrderByRankOrderAsc(investigationId).stream()
                        .map(recommendation -> new InvestigationDtos.RecommendationView(
                                recommendation.getActionKey(),
                                recommendation.getActionLabel(),
                                recommendation.getRiskLevel(),
                                recommendation.getRationale(),
                                approvalIds.get(recommendation.getActionKey()),
                                approvalStatuses.get(recommendation.getActionKey())))
                        .toList();

        return new InvestigationDtos.InvestigationDetail(
                InvestigationDtos.InvestigationSummary.from(investigation),
                hypotheses,
                recommendations,
                approvals.stream().map(approvalMapper::toSummary).toList());
    }

    private void persistSuccessful(Investigation investigation, InvestigationResult result, long durationMs) {
        investigation.setStatus(InvestigationStatus.COMPLETED);
        investigation.setConfidence(result.confidence());
        investigation.setSummary(trim(result.summary(), 4000));
        investigation.setCompletedAt(Instant.now());
        investigation.setDurationMs(durationMs);

        for (RuleFinding finding : result.findings()) {
            for (EvidenceDraft draft : finding.evidence()) {
                InvestigationEvidence item = new InvestigationEvidence();
                item.setInvestigation(investigation);
                item.setRuleKey(finding.ruleKey());
                item.setEvidenceType(draft.type() == null ? EvidenceType.METRIC : draft.type());
                item.setSource(trim(draft.source(), 160));
                item.setDescription(trim(draft.description(), 2000));
                item.setWeight(draft.weight());
                item.setHypothesisConfidence(finding.score());
                item.setReferenceId(draft.referenceId() == null ? null : trim(draft.referenceId(), 120));
                investigation.getEvidence().add(item);
            }
        }

        Map<String, String> proposerByAction = new LinkedHashMap<>();
        Set<String> actions = new LinkedHashSet<>();
        for (RuleFinding finding : result.findings()) {
            for (String actionKey : finding.recommendedActionKeys()) {
                if (actionCatalog.contains(actionKey) && actions.add(actionKey)) {
                    proposerByAction.put(actionKey, finding.title());
                }
            }
        }

        int rank = 1;
        for (String actionKey : actions) {
            if (rank > MAX_RECOMMENDATIONS) {
                break;
            }
            ActionCatalog.RemediationAction action = actionCatalog.require(actionKey);
            InvestigationRecommendation recommendation = new InvestigationRecommendation();
            recommendation.setInvestigation(investigation);
            recommendation.setActionKey(action.key());
            recommendation.setActionLabel(action.label());
            recommendation.setRiskLevel(action.riskLevel());
            recommendation.setRationale(trim(action.description() + " Proposed because: "
                    + proposerByAction.get(actionKey) + ".", 1000));
            recommendation.setRankOrder(rank++);
            investigation.getRecommendations().add(recommendation);
        }

        // Defensive: recommendations must stay inside the allowlisted catalog.
        if (investigation.getRecommendations().isEmpty()) {
            log.warn("Investigation for incident {} produced no allowlisted recommendations",
                    investigation.getIncident().getId());
        }
    }

    private String trim(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    public static Set<Role> approverRoles() {
        return Set.of(Role.ADMIN, Role.ENGINEER);
    }

    public static RiskLevel riskOf(String actionKey, ActionCatalog catalog) {
        return catalog.require(actionKey).riskLevel();
    }
}
