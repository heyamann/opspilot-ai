package com.opspilot.investigation;

import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.investigation.rules.AuthenticationFailureRule;
import com.opspilot.investigation.rules.DatabaseConnectionExhaustionRule;
import com.opspilot.investigation.rules.DependencyFailureRule;
import com.opspilot.investigation.rules.HighLatencyRule;
import com.opspilot.investigation.rules.Http500SpikeRule;
import com.opspilot.investigation.rules.MemoryPressureRule;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RuleBasedInvestigationEngineTest {

    private final RuleBasedInvestigationEngine engine = new RuleBasedInvestigationEngine(List.of(
            new DatabaseConnectionExhaustionRule(),
            new Http500SpikeRule(),
            new HighLatencyRule(),
            new AuthenticationFailureRule(),
            new DependencyFailureRule(),
            new MemoryPressureRule()));

    @Test
    void identifiesDatabaseConnectionExhaustionFromPersistedLogs() {
        List<ApplicationLog> logs = new ArrayList<>();
        logs.add(log("HikariPool-1 - Connection is not available, request timed out after 30001ms",
                "DATABASE_CONNECTION_TIMEOUT", 500, 30000, "req-1"));
        logs.add(log("Failed to acquire database connection: connection pool exhausted",
                "DATABASE_CONNECTION_TIMEOUT", 500, 30000, "req-2"));
        logs.add(log("Connection pool exhausted while writing ledger entry",
                "DATABASE_CONNECTION_TIMEOUT", 503, 30000, "req-3"));
        logs.add(log("Health probe succeeded", "INFO", 200, 18, "req-4"));

        InvestigationResult result = engine.investigate(context(logs));

        assertThat(result.findings()).isNotEmpty();
        RuleFinding primary = result.findings().get(0);
        assertThat(primary.ruleKey()).isEqualTo("DATABASE_CONNECTION_EXHAUSTION");
        assertThat(primary.score()).isBetween(70, 85);
        assertThat(primary.evidence()).isNotEmpty();
        assertThat(primary.evidence())
                .extracting(EvidenceDraft::referenceId)
                .contains("req-1");
        assertThat(primary.recommendedActionKeys()).contains(ActionCatalog.SCALE_CONNECTION_POOL);
        assertThat(result.confidence()).isBetween(25, 95);
        assertThat(result.summary()).contains("Database connection pool exhaustion");
    }

    @Test
    void returnsHonestInsufficientEvidenceResultWhenNoRuleMatches() {
        List<ApplicationLog> logs = List.of(
                log("Health probe succeeded", "INFO", 200, 18, "req-1"),
                log("Session refreshed", "INFO", 200, 30, "req-2"));

        InvestigationResult result = engine.investigate(context(logs));

        assertThat(result.findings()).isEmpty();
        assertThat(result.confidence()).isEqualTo(15);
        assertThat(result.summary()).contains("insufficient");
    }

    @Test
    void identicalInputsProduceIdenticalResults() {
        List<ApplicationLog> logs = List.of(
                log("POST /api/v1/payments returned 500", "HTTP_5XX", 500, 1200, "req-1"),
                log("POST /api/v1/payments returned 500", "HTTP_5XX", 500, 1300, "req-2"),
                log("POST /api/v1/payments returned 500", "HTTP_5XX", 500, 1400, "req-3"),
                log("POST /api/v1/payments returned 500", "HTTP_5XX", 500, 1500, "req-4"));

        InvestigationResult first = engine.investigate(context(logs));
        InvestigationResult second = engine.investigate(context(logs));

        assertThat(first.summary()).isEqualTo(second.summary());
        assertThat(first.confidence()).isEqualTo(second.confidence());
        assertThat(first.findings()).hasSameSizeAs(second.findings());
        assertThat(first.findings().get(0).ruleKey()).isEqualTo(second.findings().get(0).ruleKey());
    }

    @Test
    void failedRequestsDoNotDriveTheLatencyRule() {
        List<ApplicationLog> logs = List.of(
                log("Request failed", "HTTP_5XX", 500, 30000, "req-1"),
                log("Request failed", "HTTP_5XX", 500, 30000, "req-2"),
                log("Request failed", "HTTP_5XX", 500, 30000, "req-3"));

        InvestigationResult result = engine.investigate(context(logs));

        assertThat(result.findings())
                .extracting(RuleFinding::ruleKey)
                .doesNotContain("HIGH_LATENCY");
    }

    @Test
    void flagsMemoryPressureEvidence() {
        List<ApplicationLog> logs = List.of(
                log("Heap usage at 91 percent of limit; GC overhead elevated", "MEMORY_PRESSURE", 200, 900, "req-1"),
                log("OutOfMemory risk: heap allocation failure", "MEMORY_PRESSURE", 500, 1100, "req-2"));

        InvestigationResult result = engine.investigate(context(logs));

        assertThat(result.findings())
                .extracting(RuleFinding::ruleKey)
                .contains("MEMORY_PRESSURE");
        assertThat(result.findings().stream()
                .filter(finding -> finding.ruleKey().equals("MEMORY_PRESSURE"))
                .findFirst()
                .orElseThrow()
                .recommendedActionKeys())
                .contains(ActionCatalog.INCREASE_MEMORY_LIMIT);
    }

    private InvestigationContext context(List<ApplicationLog> logs) {
        MonitoredService service = new MonitoredService();
        service.setId(1L);
        service.setName("payment-service");
        service.setDescription("Payment processing");
        service.setEnvironment(ServiceEnvironment.PRODUCTION);
        service.setOwningTeam("Payments");
        service.setHealthStatus(HealthStatus.DEGRADED);

        Incident incident = new Incident();
        incident.setId(10L);
        incident.setReference("INC-1010");
        incident.setTitle("Authorisation failures");
        incident.setDescription("Elevated authorisation errors");
        incident.setSeverity(IncidentSeverity.CRITICAL);
        incident.setStatus(IncidentStatus.OPEN);
        incident.setService(service);
        incident.setCreatedAt(Instant.now().minus(2, ChronoUnit.HOURS));

        return new InvestigationContext(
                incident,
                service,
                logs,
                List.of(),
                List.of(),
                Instant.now().minus(72, ChronoUnit.HOURS),
                72);
    }

    private ApplicationLog log(String message, String eventType, Integer httpStatus, Integer latencyMs, String requestId) {
        ApplicationLog log = new ApplicationLog();
        log.setMessage(message);
        log.setEventType(eventType);
        log.setSeverity(httpStatus != null && httpStatus >= 500 ? LogSeverity.ERROR : LogSeverity.INFO);
        log.setHttpStatus(httpStatus);
        log.setLatencyMs(latencyMs);
        log.setRequestId(requestId);
        log.setOccurredAt(Instant.now().minus(5, ChronoUnit.MINUTES));
        return log;
    }
}
