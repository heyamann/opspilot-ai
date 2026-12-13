package com.opspilot.investigation.rules;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.enums.EvidenceType;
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
public class MemoryPressureRule implements DiagnosticRule {

    @Override
    public String key() {
        return "MEMORY_PRESSURE";
    }

    @Override
    public String title() {
        return "Memory pressure or garbage collection thrash";
    }

    @Override
    public String explanation() {
        return "Heap exhaustion warnings, aggressive garbage collection or container memory limits "
                + "cause long pauses and failed allocations. Raising the limit is a short-term mitigation; "
                + "a restart only recovers capacity temporarily.";
    }

    @Override
    public Optional<RuleFinding> evaluate(InvestigationContext context) {
        List<ApplicationLog> matches = LogSignals.matching(context.logs(), log ->
                LogSignals.messageContainsAny(log,
                        "outofmemory", "out of memory", "heap space", "gc overhead",
                        "memory pressure", "memory limit exceeded", "allocation failure"));
        if (matches.size() < 2) {
            return Optional.empty();
        }

        int score = LogSignals.clamp(65 + matches.size() * 3, 65, 82);
        List<EvidenceDraft> evidence = new ArrayList<>();
        evidence.add(new EvidenceDraft(
                EvidenceType.LOG_PATTERN,
                "application_logs",
                matches.size() + " memory pressure events recorded in the last " + context.windowHours() + " hours.",
                25,
                null));

        int samples = Math.min(3, matches.size());
        for (int index = 0; index < samples; index++) {
            ApplicationLog log = matches.get(index);
            evidence.add(new EvidenceDraft(
                    EvidenceType.LOG_PATTERN,
                    "log " + log.getId() + " (" + log.getOccurredAt() + ")",
                    log.getMessage() + (log.getRequestId() == null ? "" : " [request " + log.getRequestId() + "]"),
                    15,
                    log.getRequestId()));
        }

        evidence.add(new EvidenceDraft(
                EvidenceType.METRIC,
                "log aggregation",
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
                        ActionCatalog.INCREASE_MEMORY_LIMIT,
                        ActionCatalog.RESTART_SERVICE)));
    }
}
