package com.opspilot.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.domain.Incident;
import com.opspilot.domain.IncidentEvent;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.TelemetryEvent;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentEventRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.OrganizationMemberRepository;
import com.opspilot.repository.OrganizationRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.repository.TelemetryEventRepository;
import com.opspilot.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * One failed request produces both an application log and an error span. If both
 * carry the same trace id they describe the same failure, so they must land on one
 * incident with the occurrence counter incremented once - while every original
 * signal stays stored and linked. Different traces must never be merged.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TelemetryCorrelationIntegrationTest {

    private static final String PASSWORD = "Testing!12345";
    private static final String INGESTION_HEADER = "X-Ingestion-Key";
    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String OTHER_TRACE = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa1";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private OrganizationRepository organizationRepository;
    @Autowired
    private OrganizationMemberRepository memberRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ServiceRepository serviceRepository;
    @Autowired
    private IncidentRepository incidentRepository;
    @Autowired
    private IncidentEventRepository incidentEventRepository;
    @Autowired
    private ApplicationLogRepository logRepository;
    @Autowired
    private TelemetryEventRepository eventRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private Organization organization;
    private MonitoredService service;
    private String key;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM telemetry_events");
        jdbcTemplate.update("DELETE FROM incident_events");
        jdbcTemplate.update("DELETE FROM ingestion_credentials");
        jdbcTemplate.update("DELETE FROM application_logs");
        jdbcTemplate.update("DELETE FROM incidents");
        jdbcTemplate.update("DELETE FROM service_dependencies");
        jdbcTemplate.update("DELETE FROM services");
        jdbcTemplate.update("DELETE FROM audit_logs");
        jdbcTemplate.update("DELETE FROM organization_invitations");
        jdbcTemplate.update("DELETE FROM organization_members");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM organizations");

        Organization traceCorp = new Organization();
        traceCorp.setName("Trace Corp");
        traceCorp.setSlug("trace-corp");
        organization = organizationRepository.save(traceCorp);

        User admin = new User();
        admin.setEmail("trace@opspilot.dev");
        admin.setFullName("Trace Admin");
        admin.setPasswordHash(passwordEncoder.encode(PASSWORD));
        admin.setRole(Role.ADMIN);
        admin.setActive(true);
        admin.setOrganization(organization);
        admin = userRepository.save(admin);

        OrganizationMember member = new OrganizationMember();
        member.setOrganization(organization);
        member.setUser(admin);
        member.setRole(Role.ADMIN);
        member.setStatus(MembershipStatus.ACTIVE);
        memberRepository.save(member);

        service = new MonitoredService();
        service.setName("checkout-service");
        service.setDescription("trace correlation target");
        service.setEnvironment(ServiceEnvironment.STAGING);
        service.setOwningTeam("Platform");
        service.setHealthStatus(HealthStatus.HEALTHY);
        service.setOrganization(organization);
        service = serviceRepository.save(service);

        key = credential();
    }

    @Test
    void logAndSpanFromTheSameTraceShareOneIncidentWithoutLosingEvidence() throws Exception {
        MvcResult logResult = mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(logRecord(TRACE))))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(1))
                .andReturn();
        long incidentId = objectMapper.readTree(logResult.getResponse().getContentAsString())
                .path("incidentId").asLong();
        assertThat(incidentId).isPositive();

        // The span/event for the same request arrives separately (the sample service
        // flushes logs and spans on independent schedules).
        mockMvc.perform(post("/api/ingestion/v1/events")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("events", List.of(errorEvent(TRACE, "span-1"))))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.incidentId").value(incidentId));

        assertThat(incidentRepository.count()).isEqualTo(1);
        Incident incident = incidentRepository.findById(incidentId).orElseThrow();
        assertThat(incident.getOccurrenceCount()).isEqualTo(1);
        assertThat(incident.getSource()).isEqualTo("TELEMETRY");

        // Both original signals are retained, keep their identifiers, and point at
        // the one incident: nothing was merged away.
        assertThat(logRepository.count()).isEqualTo(1);
        assertThat(logRepository.findAll().get(0).getTraceId()).isEqualTo(TRACE);
        assertThat(logRepository.findAll().get(0).getIncident()).isNotNull();
        assertThat(logRepository.findAll().get(0).getIncident().getId()).isEqualTo(incidentId);

        assertThat(eventRepository.count()).isEqualTo(1);
        TelemetryEvent event = eventRepository.findAll().get(0);
        assertThat(event.getTraceId()).isEqualTo(TRACE);
        assertThat(event.getIncident()).isNotNull();
        assertThat(event.getIncident().getId()).isEqualTo(incidentId);

        List<IncidentEvent> timeline = incidentEventRepository.findAll();
        assertThat(timeline)
                .extracting(IncidentEvent::getEventType)
                .contains("TELEMETRY_INCIDENT_CREATED", "TELEMETRY_TRACE_CORRELATED");
    }

    @Test
    void telemetryIncidentAuditIsOrganizationScopedAndVisibleOnlyToItsTenant() throws Exception {
        postLog(TRACE, "HikariPool-1 - Connection is not available, request timed out after 30000ms");
        Long incidentId = incidentRepository.findAll().get(0).getId();

        Long auditOrganization = jdbcTemplate.queryForObject(
                "SELECT organization_id FROM audit_logs "
                        + "WHERE action = 'INCIDENT_CREATED_FROM_TELEMETRY' AND entity_id = ?",
                Long.class, String.valueOf(incidentId));
        assertThat(auditOrganization).isEqualTo(organization.getId());

        String adminToken = login("trace@opspilot.dev", PASSWORD);
        mockMvc.perform(get("/api/v1/incidents/" + incidentId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.history[0].action").value("INCIDENT_CREATED_FROM_TELEMETRY"))
                .andExpect(jsonPath("$.history[0].actorEmail").value("telemetry:checkout-service"));

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("action", "INCIDENT_CREATED_FROM_TELEMETRY")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].entityId").value(String.valueOf(incidentId)));

        // A second tenant can neither open the incident nor see its audit record.
        Organization other = new Organization();
        other.setName("Other Corp");
        other.setSlug("other-corp");
        other = organizationRepository.save(other);
        User otherAdmin = new User();
        otherAdmin.setEmail("other-admin@opspilot.dev");
        otherAdmin.setFullName("Other Admin");
        otherAdmin.setPasswordHash(passwordEncoder.encode(PASSWORD));
        otherAdmin.setRole(Role.ADMIN);
        otherAdmin.setActive(true);
        otherAdmin.setOrganization(other);
        otherAdmin = userRepository.save(otherAdmin);
        OrganizationMember otherMember = new OrganizationMember();
        otherMember.setOrganization(other);
        otherMember.setUser(otherAdmin);
        otherMember.setRole(Role.ADMIN);
        otherMember.setStatus(MembershipStatus.ACTIVE);
        memberRepository.save(otherMember);
        String otherToken = login("other-admin@opspilot.dev", PASSWORD);

        mockMvc.perform(get("/api/v1/incidents/" + incidentId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("action", "INCIDENT_CREATED_FROM_TELEMETRY")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void unrelatedFailuresProduceSeparateIncidents() throws Exception {
        // Different trace ids AND different failure signatures must never be merged.
        postLog(TRACE, "HikariPool-1 - Connection is not available, request timed out after 30000ms");
        postLog(OTHER_TRACE, "Authentication failed for user audit@example.dev");

        assertThat(incidentRepository.count()).isEqualTo(2);
        assertThat(incidentRepository.findAll())
                .allSatisfy(incident -> assertThat(incident.getOccurrenceCount()).isEqualTo(1));
        assertThat(logRepository.findAll())
                .allSatisfy(log -> assertThat(log.getIncident()).isNotNull());
    }

    @Test
    void sameFailureSignatureOnSeparateTracesKeepsCountingOccurrences() throws Exception {
        // A repeat of the same failure signature is one incident with two occurrences.
        postLog(TRACE, "HikariPool-1 - Connection is not available, request timed out after 30000ms");
        postLog(OTHER_TRACE, "HikariPool-1 - Connection is not available, request timed out after 30000ms");

        assertThat(incidentRepository.count()).isEqualTo(1);
        assertThat(incidentRepository.findAll().get(0).getOccurrenceCount()).isEqualTo(2);
    }

    @Test
    void staleTraceDoesNotReviveAnOldIncident() throws Exception {
        postLog(TRACE, "HikariPool-1 - Connection is not available, request timed out after 30000ms");
        Incident incident = incidentRepository.findAll().get(0);
        // Move the incident outside the 30 minute correlation window.
        incident.setLastSeenAt(Instant.now().minus(2, ChronoUnit.HOURS));
        incidentRepository.saveAndFlush(incident);

        mockMvc.perform(post("/api/ingestion/v1/events")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("events", List.of(errorEvent(TRACE, "span-stale"))))))
                .andExpect(status().isAccepted());

        assertThat(incidentRepository.count()).isEqualTo(2);
        assertThat(incidentRepository.findById(incident.getId()).orElseThrow().getOccurrenceCount())
                .isEqualTo(1);
    }

    // ------------------------------------------------------------------ helpers

    private void postLog(String traceId, String message) throws Exception {
        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(Map.of(
                                "timestamp", Instant.now().toString(),
                                "level", "ERROR",
                                "message", message,
                                "logger", "com.example.CheckoutService",
                                "httpStatus", 500,
                                "traceId", traceId,
                                "spanId", "00f067aa0ba902b7",
                                "exceptionClass", "java.sql.SQLTimeoutException",
                                "environment", "STAGING"))))))
                .andExpect(status().isAccepted());
    }

    private Map<String, Object> logRecord(String traceId) {
        return Map.of(
                "timestamp", Instant.now().toString(),
                "level", "ERROR",
                "message", "HikariPool-1 - Connection is not available, request timed out after 30000ms",
                "logger", "com.example.CheckoutService",
                "httpStatus", 500,
                "traceId", traceId,
                "spanId", "00f067aa0ba902b7",
                "exceptionClass", "java.sql.SQLTimeoutException",
                "environment", "STAGING");
    }

    private Map<String, Object> errorEvent(String traceId, String dedupeKey) {
        return Map.ofEntries(
                Map.entry("timestamp", Instant.now().toString()),
                Map.entry("name", "GET /api/checkout"),
                Map.entry("eventType", "SPAN"),
                Map.entry("severity", "ERROR"),
                Map.entry("message", "Span GET /api/checkout completed with an error"),
                Map.entry("traceId", traceId),
                Map.entry("spanId", "00f067aa0ba902b7"),
                Map.entry("httpStatus", 500),
                Map.entry("exceptionClass", "SpanError"),
                Map.entry("dedupeKey", dedupeKey),
                Map.entry("environment", "STAGING"));
    }

    private String login(String email, String password) throws Exception {
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString())
                .path("accessToken").asText();
    }

    private String credential() throws Exception {
        String token = login("trace@opspilot.dev", PASSWORD);

        MvcResult created = mockMvc.perform(post("/api/v1/services/" + service.getId() + "/credentials")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "trace key"))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(created.getResponse().getContentAsString()).path("token").asText();
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
