package com.opspilot.service;

import com.opspilot.domain.Incident;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.Organization;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.OrganizationRepository;
import com.opspilot.repository.ServiceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AuditOrganizationBackfillIntegrationTest {

    private static final Instant ORIGINAL_TIME = Instant.parse("2026-01-02T03:04:05Z");

    @Autowired
    private AuditOrganizationBackfillService backfillService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private OrganizationRepository organizationRepository;
    @Autowired
    private ServiceRepository serviceRepository;
    @Autowired
    private IncidentRepository incidentRepository;

    private Organization owningOrganization;
    private Organization otherOrganization;
    private MonitoredService service;
    private Incident incident;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM action_executions");
        jdbcTemplate.update("DELETE FROM approval_requests");
        jdbcTemplate.update("DELETE FROM investigation_recommendations");
        jdbcTemplate.update("DELETE FROM investigation_evidence");
        jdbcTemplate.update("DELETE FROM investigations");
        jdbcTemplate.update("DELETE FROM incident_comments");
        jdbcTemplate.update("DELETE FROM incident_events");
        jdbcTemplate.update("DELETE FROM metric_samples");
        jdbcTemplate.update("DELETE FROM telemetry_events");
        jdbcTemplate.update("DELETE FROM application_logs");
        jdbcTemplate.update("DELETE FROM ingestion_credentials");
        jdbcTemplate.update("DELETE FROM service_dependencies");
        jdbcTemplate.update("DELETE FROM incidents");
        jdbcTemplate.update("DELETE FROM services");
        jdbcTemplate.update("DELETE FROM organization_invitations");
        jdbcTemplate.update("DELETE FROM organization_members");
        jdbcTemplate.update("DELETE FROM audit_logs");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM organizations");

        owningOrganization = organization("Owning Org", "owning-org");
        otherOrganization = organization("Other Org", "other-org");

        service = new MonitoredService();
        service.setName("backfill-service");
        service.setDescription("backfill target");
        service.setEnvironment(ServiceEnvironment.PRODUCTION);
        service.setOwningTeam("Platform");
        service.setHealthStatus(HealthStatus.HEALTHY);
        service.setOrganization(owningOrganization);
        service = serviceRepository.save(service);

        incident = new Incident();
        incident.setReference("INC-9001");
        incident.setTitle("Backfill incident");
        incident.setDescription("Historical incident used by the backfill test");
        incident.setSeverity(IncidentSeverity.HIGH);
        incident.setStatus(IncidentStatus.OPEN);
        incident.setService(service);
        incident.setOrganization(owningOrganization);
        incident.setSource("TELEMETRY");
        incident.setOccurrenceCount(1);
        incident.setLastSeenAt(ORIGINAL_TIME);
        incident = incidentRepository.save(incident);
    }

    @Test
    void backfillFillsUnambiguousRowsPreservesMetadataAndIsIdempotent() {
        long incidentAuditId = audit(null, "INCIDENT_CREATED_FROM_TELEMETRY", "INCIDENT",
                String.valueOf(incident.getId()), "Original incident details");
        long serviceAuditId = audit(null, "SERVICE_HEALTH_CHECKED", "SERVICE",
                String.valueOf(service.getId()), "Original service details");
        long ambiguousIncidentAuditId = audit(null, "INCIDENT_CREATED", "INCIDENT",
                "999999", "Incident no longer exists");
        long ambiguousToolAuditId = audit(null, "TOOL_EXECUTED", "TOOL",
                "attach_supporting_logs", "Tool entity ids are keys, not row ids");
        long alreadyScopedAuditId = audit(otherOrganization.getId(), "INCIDENT_CREATED", "INCIDENT",
                String.valueOf(incident.getId()), "Explicitly scoped row");

        AuditOrganizationBackfillService.BackfillResult first = backfillService.backfill();

        assertThat(first.corrected()).isEqualTo(2);
        assertThat(first.incidents()).isEqualTo(1);
        assertThat(first.services()).isEqualTo(1);
        assertThat(first.unresolved()).isEqualTo(2);
        assertThat(organizationOf(incidentAuditId)).isEqualTo(owningOrganization.getId());
        assertThat(organizationOf(serviceAuditId)).isEqualTo(owningOrganization.getId());

        // Only organization_id changes: action, actor, details and timestamp survive.
        Map<String, Object> repaired = jdbcTemplate.queryForMap(
                "SELECT action, actor_email, details, created_at, organization_id FROM audit_logs WHERE id = ?",
                incidentAuditId);
        assertThat(repaired.get("action")).isEqualTo("INCIDENT_CREATED_FROM_TELEMETRY");
        assertThat(repaired.get("actor_email")).isEqualTo("telemetry:backfill-service");
        assertThat(repaired.get("details")).isEqualTo("Original incident details");
        assertThat(((java.time.OffsetDateTime) repaired.get("created_at")).toInstant())
                .isEqualTo(ORIGINAL_TIME);
        assertThat(((Number) repaired.get("organization_id")).longValue())
                .isEqualTo(owningOrganization.getId());

        // Ambiguous ownership is never guessed, and explicit scoping is not rewritten.
        assertThat(organizationOf(ambiguousIncidentAuditId)).isNull();
        assertThat(organizationOf(ambiguousToolAuditId)).isNull();
        assertThat(organizationOf(alreadyScopedAuditId)).isEqualTo(otherOrganization.getId());

        AuditOrganizationBackfillService.BackfillResult second = backfillService.backfill();
        assertThat(second.corrected()).isZero();
        assertThat(second.unresolved()).isEqualTo(2);
        assertThat(organizationOf(incidentAuditId)).isEqualTo(owningOrganization.getId());
    }

    private long audit(Long organizationId, String action, String entityType, String entityId, String details) {
        jdbcTemplate.update("""
                        INSERT INTO audit_logs
                            (actor_email, action, entity_type, entity_id, outcome, details,
                             organization_id, created_at)
                        VALUES (?, ?, ?, ?, 'SUCCESS', ?, ?, ?)
                        """,
                "telemetry:backfill-service", action, entityType, entityId, details,
                organizationId, Timestamp.from(ORIGINAL_TIME));
        return jdbcTemplate.queryForObject("SELECT max(id) FROM audit_logs", Long.class);
    }

    private Long organizationOf(long auditId) {
        return jdbcTemplate.queryForObject(
                "SELECT organization_id FROM audit_logs WHERE id = ?", Long.class, auditId);
    }

    private Organization organization(String name, String slug) {
        Organization entity = new Organization();
        entity.setName(name);
        entity.setSlug(slug);
        return organizationRepository.save(entity);
    }
}
