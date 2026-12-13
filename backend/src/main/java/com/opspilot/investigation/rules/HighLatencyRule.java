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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

@Component
public class HighLatencyRule implements DiagnosticRule {

    @Override
    public String key() {
        return "HIGH_LATENCY";
    }

    @Override
    public String title() {
        return "Elevated request latency";
    }

    @Override
    public String explanation() {
        return "Average and tail latency above the service budget usually point to a saturated dependency, "
                + "insufficient replicas or thread-pool starvation. Circuit breaking limits the blast radius "
                + "while capacity is restored.";
    }

    @Override
    public Optional<RuleFinding> evaluate(InvestigationContext context) {
        // Failed requests are excluded: their duration is dominated by timeouts and
        // is already attributed by the error-specific rules.
        List<Integer> latencies = context.logs().stream()
                .filter(log -> log.getHttpStatus() == null || log.getHttpStatus() < 500)
                .map(ApplicationLog::getLatencyMs)
                .filter(Objects::nonNull)
                .filter(value -> value > 0)
                .sorted()
                .toList();
        if (latencies.size() < 3) {
            return Optional.empty();
        }

        double average = latencies.stream().mapToInt(Integer::intValue).average().orElse(0);
        int index = Math.max(0, (int) Math.ceil(latencies.size() * 0.95) - 1);
        int p95 = latencies.get(index);
        int max = latencies.get(latencies.size() - 1);

        if (average < 800 && p95 < 1500) {
            return Optional.empty();
        }

        int score = LogSignals.clamp(50 + (int) (average / 200), 50, 75);
        List<EvidenceDraft> evidence = new ArrayList<>();
        evidence.add(new EvidenceDraft(
                EvidenceType.METRIC,
                "log timing fields",
                String.format(Locale.ROOT,
                        "Latency across %d timed requests: average %.0f ms, p95 %d ms, maximum %d ms.",
                        latencies.size(), average, p95, max),
                25,
                null));

        long slowRequests = latencies.stream().filter(value -> value >= 1500).count();
        evidence.add(new EvidenceDraft(
                EvidenceType.METRIC,
                "log aggregation",
                slowRequests + " requests exceeded 1500 ms in the observed window.",
                15,
                null));

        List<ApplicationLog> slowest = context.logs().stream()
                .filter(log -> log.getHttpStatus() == null || log.getHttpStatus() < 500)
                .filter(log -> log.getLatencyMs() != null && log.getLatencyMs() >= 1500)
                .sorted(Comparator.comparingInt(ApplicationLog::getLatencyMs).reversed())
                .limit(3)
                .toList();
        for (ApplicationLog log : slowest) {
            evidence.add(new EvidenceDraft(
                    EvidenceType.LOG_PATTERN,
                    "log " + log.getId() + " (" + log.getOccurredAt() + ")",
                    log.getLatencyMs() + " ms for " + log.getMessage()
                            + (log.getRequestId() == null ? "" : " [request " + log.getRequestId() + "]"),
                    10,
                    log.getRequestId()));
        }

        return Optional.of(new RuleFinding(
                key(),
                title(),
                explanation(),
                score,
                List.copyOf(evidence),
                List.of(
                        ActionCatalog.ENABLE_CIRCUIT_BREAKER,
                        ActionCatalog.SCALE_SERVICE,
                        ActionCatalog.RESTART_SERVICE)));
    }
}
