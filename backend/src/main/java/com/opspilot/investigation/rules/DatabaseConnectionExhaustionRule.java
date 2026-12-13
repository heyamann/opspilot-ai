package com.opspilot.investigation.rules;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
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
public class DatabaseConnectionExhaustionRule implements DiagnosticRule {

    @Override
    public String key() {
        return "DATABASE_CONNECTION_EXHAUSTION";
    }

    @Override
    public String title() {
        return "Database connection pool exhaustion";
    }

    @Override
    public String explanation() {
        return "Repeated connection timeouts or pool saturation means the service cannot acquire a database "
                + "connection within its wait budget. Common causes are an undersized pool, leaked connections "
                + "or a slow database. Fixing the pool before restarting avoids a repeat outage.";
    }

    @Override
    public Optional<RuleFinding> evaluate(InvestigationContext context) {
        List<ApplicationLog> matches = LogSignals.matching(context.logs(), this::isSignal);
        if (matches.size() < 2) {
            return Optional.empty();
        }

        int score = LogSignals.clamp(70 + matches.size() * 2, 70, 85);
        List<EvidenceDraft> evidence = new ArrayList<>();
        evidence.add(new EvidenceDraft(
                EvidenceType.LOG_PATTERN,
                "application_logs",
                matches.size() + " database connection failures were recorded in the last "
                        + context.windowHours() + " hours.",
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

        int total = Math.max(context.logs().size(), 1);
        evidence.add(new EvidenceDraft(
                EvidenceType.METRIC,
                "log aggregation",
                String.format(Locale.ROOT, "%d of %d collected events (%.1f%%) match database connection failure signals.",
                        matches.size(), context.logs().size(), matches.size() * 100.0 / total),
                10,
                null));

        Optional<Incident> similar = context.historicalIncidents().stream()
                .filter(incident -> incident.getTitle().toLowerCase(Locale.ROOT).contains("database")
                        || incident.getTitle().toLowerCase(Locale.ROOT).contains("connection"))
                .findFirst();
        similar.ifPresent(incident -> evidence.add(new EvidenceDraft(
                EvidenceType.HISTORICAL_INCIDENT,
                "incident " + incident.getReference(),
                "A previous incident on this service shows the same database pattern: " + incident.getTitle(),
                10,
                incident.getReference())));

        return Optional.of(new RuleFinding(
                key(),
                title(),
                explanation(),
                score,
                List.copyOf(evidence),
                List.of(
                        ActionCatalog.SCALE_CONNECTION_POOL,
                        ActionCatalog.RUN_CONNECTION_DIAGNOSTICS,
                        ActionCatalog.RESTART_SERVICE)));
    }

    private boolean isSignal(ApplicationLog log) {
        return LogSignals.eventTypeEquals(log, "DATABASE_CONNECTION_TIMEOUT")
                || LogSignals.eventTypeEquals(log, "CONNECTION_POOL_EXHAUSTED")
                || LogSignals.messageContainsAny(log,
                "connection pool", "connection timeout", "too many connections",
                "connection refused", "pool exhausted", "acquire connection");
    }
}
