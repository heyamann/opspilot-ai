package com.opspilot.investigation.rules;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.ServiceDependency;
import com.opspilot.domain.enums.EvidenceType;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.investigation.ActionCatalog;
import com.opspilot.investigation.DiagnosticRule;
import com.opspilot.investigation.EvidenceDraft;
import com.opspilot.investigation.InvestigationContext;
import com.opspilot.investigation.LogSignals;
import com.opspilot.investigation.RuleFinding;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class DependencyFailureRule implements DiagnosticRule {

    @Override
    public String key() {
        return "DEPENDENCY_FAILURE";
    }

    @Override
    public String title() {
        return "Upstream dependency degradation";
    }

    @Override
    public String explanation() {
        return "Failures cluster around a declared dependency rather than the service itself. "
                + "Probing the dependency and short-circuiting calls prevents cascading retries from "
                + "amplifying the outage.";
    }

    @Override
    public Optional<RuleFinding> evaluate(InvestigationContext context) {
        List<ServiceDependency> unhealthy = context.dependencies().stream()
                .filter(dependency -> dependency.getDependsOnService().getHealthStatus() == HealthStatus.DEGRADED
                        || dependency.getDependsOnService().getHealthStatus() == HealthStatus.DOWN)
                .toList();
        List<ApplicationLog> signals = LogSignals.matching(context.logs(),
                log -> LogSignals.eventTypeEquals(log, "DEPENDENCY_FAILURE")
                        || LogSignals.messageContainsAny(log,
                        "upstream", "dependency unavailable", "circuit open",
                        "downstream timeout", "service unavailable", "503"));

        if (unhealthy.isEmpty() && signals.size() < 2) {
            return Optional.empty();
        }

        int score = LogSignals.clamp(
                65 + unhealthy.size() * 10 + Math.min(10, signals.size()),
                65,
                85);
        List<EvidenceDraft> evidence = new ArrayList<>();

        for (ServiceDependency dependency : unhealthy) {
            evidence.add(new EvidenceDraft(
                    EvidenceType.SERVICE_DEPENDENCY,
                    "dependency " + dependency.getDependsOnService().getName(),
                    "Declared " + dependency.getDependencyType() + " dependency is currently "
                            + dependency.getDependsOnService().getHealthStatus() + ".",
                    20,
                    String.valueOf(dependency.getDependsOnService().getId())));
        }

        if (!signals.isEmpty()) {
            evidence.add(new EvidenceDraft(
                    EvidenceType.LOG_PATTERN,
                    "application_logs",
                    signals.size() + " log events reference an upstream or dependency failure.",
                    15,
                    null));
            int samples = Math.min(2, signals.size());
            for (int index = 0; index < samples; index++) {
                ApplicationLog log = signals.get(index);
                evidence.add(new EvidenceDraft(
                        EvidenceType.LOG_PATTERN,
                        "log " + log.getId() + " (" + log.getOccurredAt() + ")",
                        log.getMessage() + (log.getRequestId() == null ? "" : " [request " + log.getRequestId() + "]"),
                        10,
                        log.getRequestId()));
            }
        }

        evidence.add(new EvidenceDraft(
                EvidenceType.SERVICE_HEALTH,
                "service catalog",
                "The affected service " + context.service().getName() + " is reported as "
                        + context.service().getHealthStatus() + " by the last recorded health check.",
                5,
                String.valueOf(context.service().getId())));

        return Optional.of(new RuleFinding(
                key(),
                title(),
                explanation(),
                score,
                List.copyOf(evidence),
                List.of(
                        ActionCatalog.RUN_DEPENDENCY_HEALTHCHECK,
                        ActionCatalog.ENABLE_CIRCUIT_BREAKER,
                        ActionCatalog.DRAIN_TRAFFIC)));
    }
}
