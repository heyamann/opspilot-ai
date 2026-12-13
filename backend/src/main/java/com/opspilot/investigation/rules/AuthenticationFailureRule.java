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
public class AuthenticationFailureRule implements DiagnosticRule {

    @Override
    public String key() {
        return "AUTHENTICATION_FAILURES";
    }

    @Override
    public String title() {
        return "Concentrated authentication failures";
    }

    @Override
    public String explanation() {
        return "A burst of 401 or 403 responses can come from expired tokens, a bad credential rotation "
                + "or credential stuffing. Rate limiting is low risk; credential rotation is high risk and "
                + "must be confirmed by an administrator before execution.";
    }

    @Override
    public Optional<RuleFinding> evaluate(InvestigationContext context) {
        List<ApplicationLog> matches = LogSignals.matching(context.logs(),
                log -> (log.getHttpStatus() != null && (log.getHttpStatus() == 401 || log.getHttpStatus() == 403))
                        || LogSignals.messageContainsAny(log,
                        "authentication failed", "invalid credentials", "jwt expired",
                        "unauthorized", "invalid token"));
        if (matches.size() < 3) {
            return Optional.empty();
        }

        int score = LogSignals.clamp(55 + matches.size() * 2, 55, 82);
        List<EvidenceDraft> evidence = new ArrayList<>();
        evidence.add(new EvidenceDraft(
                EvidenceType.LOG_PATTERN,
                "application_logs",
                matches.size() + " authentication or authorization failures observed in the last "
                        + context.windowHours() + " hours.",
                25,
                null));

        long distinctRequests = matches.stream()
                .map(ApplicationLog::getRequestId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .count();
        evidence.add(new EvidenceDraft(
                EvidenceType.METRIC,
                "log aggregation",
                distinctRequests + " distinct request ids are involved, which helps separate one broken client from a broad attack.",
                15,
                null));

        int samples = Math.min(3, matches.size());
        for (int index = 0; index < samples; index++) {
            ApplicationLog log = matches.get(index);
            evidence.add(new EvidenceDraft(
                    EvidenceType.LOG_PATTERN,
                    "log " + log.getId() + " (" + log.getOccurredAt() + ")",
                    (log.getHttpStatus() == null ? "" : "HTTP " + log.getHttpStatus() + " — ") + log.getMessage(),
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
                        ActionCatalog.APPLY_RATE_LIMIT,
                        ActionCatalog.ROTATE_CREDENTIALS)));
    }
}
