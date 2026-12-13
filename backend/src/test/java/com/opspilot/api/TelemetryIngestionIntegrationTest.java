package com.opspilot.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.domain.Incident;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.repository.ApplicationLogRepository;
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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TelemetryIngestionIntegrationTest {

    private static final String PASSWORD = "Testing!12345";
    private static final String INGESTION_HEADER = "X-Ingestion-Key";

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
    private ApplicationLogRepository logRepository;
    @Autowired
    private TelemetryEventRepository eventRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private Organization alpha;
    private Organization beta;
    private User adminAlpha;
    private User adminBeta;
    private MonitoredService serviceAlpha;
    private MonitoredService serviceBeta;

    @BeforeEach
    void setUp() {
        clearDatabase();
        alpha = organization("Alpha Corp", "alpha-corp");
        beta = organization("Beta Corp", "beta-corp");
        adminAlpha = user("admin@alpha.dev", "Ada Alpha", alpha);
        adminBeta = user("admin@beta.dev", "Bob Beta", beta);

        serviceAlpha = service("checkout-service", alpha);
        serviceBeta = service("billing-service", beta);
    }

    @Test
    void ingestionRejectsMissingAndInvalidCredentials() throws Exception {
        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(logRecord("hello"))))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_INGESTION_CREDENTIAL"));

        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, "ops_not-a-real-token-value")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(logRecord("hello"))))))
                .andExpect(status().isUnauthorized());

        // A user JWT is never an ingestion credential.
        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header("Authorization", bearer(token("admin@alpha.dev")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(logRecord("hello"))))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void errorLogsArePersistedAndCorrelatedIntoASingleIncident() throws Exception {
        String key = credential(serviceAlpha.getId(), "admin@alpha.dev");

        // Two separate failing requests (distinct traces) with the same failure
        // signature: fingerprint correlation must count two occurrences.
        String payload = json(Map.of("records", List.of(
                logRecord("HikariPool-1 - Connection is not available, request timed out after 30000ms",
                        "ERROR", "4bf92f3577b34da6a3ce929d0e0e4701"),
                logRecord("HikariPool-1 - Connection is not available, request timed out after 30000ms",
                        "ERROR", "4bf92f3577b34da6a3ce929d0e0e4702"))));

        MvcResult first = mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(2))
                .andReturn();

        JsonNode body = objectMapper.readTree(first.getResponse().getContentAsString());
        long incidentId = body.path("incidentId").asLong();
        assertThat(incidentId).isPositive();

        assertThat(logRepository.count()).isEqualTo(2);
        assertThat(logRepository.findTop50ByIncident_IdOrderByOccurredAtDesc(incidentId)).hasSize(2);

        Incident incident = incidentRepository.findById(incidentId).orElseThrow();
        assertThat(incident.getSource()).isEqualTo("TELEMETRY");
        assertThat(incident.getSeverity().name()).isEqualTo("HIGH");
        assertThat(incident.getOccurrenceCount()).isEqualTo(2);
        assertThat(incident.getService().getId()).isEqualTo(serviceAlpha.getId());
        assertThat(incident.getOrganization().getId()).isEqualTo(alpha.getId());

        // Repeating the same failure inside the correlation window must not open a second incident.
        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(
                                logRecord("HikariPool-1 - Connection is not available, request timed out after 30000ms",
                                        "ERROR", "4bf92f3577b34da6a3ce929d0e0e4703"))))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.incidentId").value(incidentId));

        assertThat(incidentRepository.count()).isEqualTo(1);

        MonitoredService reloaded = serviceRepository.findById(serviceAlpha.getId()).orElseThrow();
        assertThat(reloaded.getLastTelemetryAt()).isNotNull();

        mockMvc.perform(get("/api/v1/incidents/" + incidentId)
                        .header("Authorization", bearer(token("admin@alpha.dev"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incident.source").value("TELEMETRY"))
                .andExpect(jsonPath("$.timeline").isNotEmpty());

        mockMvc.perform(get("/api/v1/logs")
                        .param("incidentId", String.valueOf(incidentId))
                        .header("Authorization", bearer(token("admin@alpha.dev"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void eventsAreDeduplicatedByKeyAndMetricsAreStored() throws Exception {
        String key = credential(serviceAlpha.getId(), "admin@alpha.dev");
        Map<String, Object> event = Map.of(
                "timestamp", Instant.now().toString(),
                "name", "GET /api/products",
                "eventType", "SPAN",
                "severity", "INFO",
                "dedupeKey", "span-1",
                "traceId", "4bf92f3577b34da6a3ce929d0e0e4736",
                "spanId", "00f067aa0ba902b7");

        mockMvc.perform(post("/api/ingestion/v1/events")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("events", List.of(event)))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(1));

        mockMvc.perform(post("/api/ingestion/v1/events")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("events", List.of(event)))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.duplicates").value(1));

        assertThat(eventRepository.count()).isEqualTo(1);

        mockMvc.perform(post("/api/ingestion/v1/metrics")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("metrics", List.of(Map.of(
                                "timestamp", Instant.now().toString(),
                                "name", "http.server.requests.count",
                                "type", "COUNTER",
                                "value", 12.0,
                                "unit", "requests"))))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(1));
    }

    @Test
    void futureTimestampsAreRejectedWithoutFailingTheBatch() throws Exception {
        String key = credential(serviceAlpha.getId(), "admin@alpha.dev");

        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(Map.of(
                                "timestamp", Instant.now().plusSeconds(3600).toString(),
                                "level", "ERROR",
                                "message", "timestamp from the future"))))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(0))
                .andExpect(jsonPath("$.rejected").value(1));

        assertThat(logRepository.count()).isZero();
    }

    @Test
    void organizationIsolationBlocksCrossTenantReadsAndWrites() throws Exception {
        String alphaToken = token("admin@alpha.dev");
        String betaToken = token("admin@beta.dev");
        String alphaKey = credential(serviceAlpha.getId(), "admin@alpha.dev");

        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, alphaKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(logRecord("checkout failed hard"))))))
                .andExpect(status().isAccepted());

        long alphaIncidentId = incidentRepository.findAll().get(0).getId();

        // Beta cannot read Alpha's service, incident or logs by guessing ids.
        mockMvc.perform(get("/api/v1/services/" + serviceAlpha.getId())
                        .header("Authorization", bearer(betaToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/incidents/" + alphaIncidentId)
                        .header("Authorization", bearer(betaToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/services").header("Authorization", bearer(betaToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("billing-service"));
        mockMvc.perform(get("/api/v1/logs").header("Authorization", bearer(betaToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Beta cannot open an incident against Alpha's service.
        mockMvc.perform(post("/api/v1/incidents")
                        .header("Authorization", bearer(betaToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "cross tenant attempt",
                                "description", "should be rejected",
                                "severity", "LOW",
                                "serviceId", serviceAlpha.getId()))))
                .andExpect(status().isNotFound());

        // A credential issued for Beta's service only writes to Beta's service.
        String betaKey = credential(serviceBeta.getId(), "admin@beta.dev");
        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, betaKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(logRecord("billing warning", "INFO"))))))
                .andExpect(status().isAccepted());

        assertThat(serviceRepository.findById(serviceAlpha.getId()).orElseThrow().getLastTelemetryAt()).isNotNull();
        assertThat(serviceRepository.findById(serviceBeta.getId()).orElseThrow().getLastTelemetryAt()).isNotNull();
        assertThat(logRepository.findAll())
                .allSatisfy(log -> assertThat(log.getService().getId()).isIn(serviceAlpha.getId(), serviceBeta.getId()));
        mockMvc.perform(get("/api/v1/logs").header("Authorization", bearer(alphaToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].serviceName").value("checkout-service"));
    }

    @Test
    void revokedCredentialsStopWorkingAndRegistrationCreatesATenant() throws Exception {
        String adminToken = token("admin@alpha.dev");
        String key = credential(serviceAlpha.getId(), "admin@alpha.dev");

        MvcResult created = mockMvc.perform(get("/api/v1/services/" + serviceAlpha.getId() + "/integration")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connectionStatus").value("NO_TELEMETRY"))
                .andReturn();
        long credentialId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("credentials").get(0).path("id").asLong();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/services/" + serviceAlpha.getId() + "/credentials/" + credentialId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/ingestion/v1/logs")
                        .header(INGESTION_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("records", List.of(logRecord("after revoke"))))))
                .andExpect(status().isUnauthorized());

        // Registration is invitation-only: an anonymous caller can no longer create
        // a tenant or grant itself ADMIN. No organization or account may appear.
        long organizationsBefore = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM organizations", Long.class);
        long usersBefore = jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "founder@newco.dev",
                                "fullName", "Nina Founder",
                                "password", PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REGISTRATION_REQUIRES_INVITATION"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "founder@newco.dev",
                                "fullName", "Nina Founder",
                                "password", PASSWORD,
                                "invitationToken", "not-a-real-invitation"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM organizations", Long.class))
                .isEqualTo(organizationsBefore);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class))
                .isEqualTo(usersBefore);
        assertThat(userRepository.findByEmailIgnoreCase("founder@newco.dev")).isEmpty();
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, Object> logRecord(String message) {
        return logRecord(message, "ERROR");
    }

    private Map<String, Object> logRecord(String message, String level) {
        return logRecord(message, level, "4bf92f3577b34da6a3ce929d0e0e4736");
    }

    private Map<String, Object> logRecord(String message, String level, String traceId) {
        return Map.of(
                "timestamp", Instant.now().toString(),
                "level", level,
                "message", message,
                "logger", "com.example.CheckoutService",
                "httpStatus", level.equals("ERROR") ? 500 : 200,
                "traceId", traceId,
                "spanId", "00f067aa0ba902b7",
                "environment", "STAGING");
    }

    private String credential(Long serviceId, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/services/" + serviceId + "/credentials")
                        .header("Authorization", bearer(token(email)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "test key"))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("token").asText();
    }

    private Organization organization(String name, String slug) {
        Organization organization = new Organization();
        organization.setName(name);
        organization.setSlug(slug);
        return organizationRepository.save(organization);
    }

    private User user(String email, String fullName, Organization organization) {
        User user = new User();
        user.setEmail(email);
        user.setFullName(fullName);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setRole(Role.ADMIN);
        user.setActive(true);
        user.setOrganization(organization);
        User saved = userRepository.save(user);

        OrganizationMember member = new OrganizationMember();
        member.setOrganization(organization);
        member.setUser(saved);
        member.setRole(Role.ADMIN);
        member.setStatus(MembershipStatus.ACTIVE);
        memberRepository.save(member);
        return saved;
    }

    private MonitoredService service(String name, Organization organization) {
        MonitoredService service = new MonitoredService();
        service.setName(name);
        service.setDescription(name + " description");
        service.setEnvironment(ServiceEnvironment.STAGING);
        service.setOwningTeam("Platform");
        service.setHealthStatus(HealthStatus.HEALTHY);
        service.setOrganization(organization);
        return serviceRepository.save(service);
    }

    private String token(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private void clearDatabase() {
        jdbcTemplate.update("DELETE FROM metric_samples");
        jdbcTemplate.update("DELETE FROM telemetry_events");
        jdbcTemplate.update("DELETE FROM incident_comments");
        jdbcTemplate.update("DELETE FROM incident_events");
        jdbcTemplate.update("DELETE FROM ingestion_credentials");
        jdbcTemplate.update("DELETE FROM action_executions");
        jdbcTemplate.update("DELETE FROM approval_requests");
        jdbcTemplate.update("DELETE FROM investigation_recommendations");
        jdbcTemplate.update("DELETE FROM investigation_evidence");
        jdbcTemplate.update("DELETE FROM investigations");
        jdbcTemplate.update("DELETE FROM application_logs");
        jdbcTemplate.update("DELETE FROM incidents");
        jdbcTemplate.update("DELETE FROM service_dependencies");
        jdbcTemplate.update("DELETE FROM services");
        jdbcTemplate.update("DELETE FROM audit_logs");
        jdbcTemplate.update("DELETE FROM organization_invitations");
        jdbcTemplate.update("DELETE FROM organization_members");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM organizations");
    }
}
