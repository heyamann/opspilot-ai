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
import java.util.Locale;
import java.util.Optional;

@Component
public class Http500SpikeRule implements DiagnosticRule {

    @Override
    public String key() {
        return "HTTP_500_SPIKE";
    }

    @Override
    public String title() {
        return "Server error spike (HTTP 5xx)";
    }

    @Override
    public String explanation() {
        return "A concentrated set of HTTP 5xx responses indicates unhandled server-side failures. "
                + "When the spike begins after a release, rolling back is usually safer than patching forward, "
                + "but the change history should be verified before the rollback is approved.";
    }

    @Override
    public Optional<RuleFinding> evaluate(InvestigationContext context) {
        List<ApplicationLog> matches = LogSignals.matching(context.logs(),
                log -> log.getHttpStatus() != null && log.getHttpStatus() >= 500);
        if (matches.size() < 4) {
            return Optional.empty();
        }

        int score = LogSignals.clamp(55 + matches.size() * 2, 55, 82);
        List<EvidenceDraft> evidence = new ArrayList<>();
        evidence.add(new EvidenceDraft(
                EvidenceType.LOG_PATTERN,
                "application_logs",
                matches.size() + " responses with HTTP status 5xx were recorded in the last "
                        + context.windowHours() + " hours.",
                25,
                null));

        int samples = Math.min(3, matches.size());
        for (int index = 0; index < samples; index++) {
            ApplicationLog log = matches.get(index);
            evidence.add(new EvidenceDraft(
                    EvidenceType.LOG_PATTERN,
                    "log " + log.getId() + " (" + log.getOccurredAt() + ")",
                    "HTTP " + log.getHttpStatus() + " — " + log.getMessage()
                            + (log.getErrorCode() == null ? "" : " [" + log.getErrorCode() + "]"),
                    15,
                    log.getRequestId()));
        }

        long errorRateBase = context.logs().stream().filter(log -> log.getHttpStatus() != null).count();
        if (errorRateBase > 0) {
            evidence.add(new EvidenceDraft(
                    EvidenceType.METRIC,
                    "log aggregation",
                    String.format(Locale.ROOT, "%.1f%% of HTTP requests in the window failed with a 5xx status.",
                            matches.size() * 100.0 / errorRateBase),
                    10,
                    null));
        }

        return Optional.of(new RuleFinding(
                key(),
                title(),
                explanation(),
                score,
                List.copyOf(evidence),
                List.of(
                        ActionCatalog.ROLLBACK_DEPLOYMENT,
                        ActionCatalog.RESTART_SERVICE,
                        ActionCatalog.ENABLE_CIRCUIT_BREAKER)));
    }
}
