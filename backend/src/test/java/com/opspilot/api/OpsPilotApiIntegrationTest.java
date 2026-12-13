package com.opspilot.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.domain.ApplicationLog;
import com.opspilot.domain.Incident;
import com.opspilot.domain.MetricSample;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.domain.enums.Role;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.repository.ApplicationLogRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.MetricSampleRepository;
import com.opspilot.repository.OrganizationMemberRepository;
import com.opspilot.repository.OrganizationRepository;
import com.opspilot.repository.ServiceRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpsPilotApiIntegrationTest {

    private static final String PASSWORD = "Testing!12345";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ServiceRepository serviceRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private ApplicationLogRepository logRepository;

    @Autowired
    private MetricSampleRepository metricSampleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private OrganizationMemberRepository organizationMemberRepository;

    private Organization organization;
    private User admin;
    private User engineer;
    private User secondEngineer;
    private User viewer;
    private MonitoredService paymentService;
    private Incident incident;

    @BeforeEach
    void setUp() {
        clearDatabase();
        organization = new Organization();
        organization.setName("Test Organization");
        organization.setSlug("test-organization");
        organization.setDescription("Primary tenant for API tests");
        organization = organizationRepository.save(organization);

        admin = userRepository.save(user("admin@test.dev", "Avery Admin", Role.ADMIN));
        engineer = userRepository.save(user("engineer@test.dev", "Maya Engineer", Role.ENGINEER));
        secondEngineer = userRepository.save(user("jordan@test.dev", "Jordan Engineer", Role.ENGINEER));
        viewer = userRepository.save(user("viewer@test.dev", "Sam Viewer", Role.VIEWER));

        paymentService = new MonitoredService();
        paymentService.setName("payment-service");
        paymentService.setDescription("Payment processing");
        paymentService.setEnvironment(ServiceEnvironment.PRODUCTION);
        paymentService.setOwningTeam("Payments");
        paymentService.setHealthStatus(HealthStatus.DEGRADED);
        paymentService.setLastHealthCheckAt(Instant.now().minus(10, ChronoUnit.MINUTES));
        paymentService.setOrganization(organization);
        paymentService = serviceRepository.save(paymentService);

        incident = new Incident();
        incident.setReference("INC-2001");
        incident.setTitle("Payment authorisation failures");
        incident.setDescription("Authorisation error rate above threshold");
        incident.setSeverity(IncidentSeverity.CRITICAL);
        incident.setStatus(IncidentStatus.OPEN);
        incident.setService(paymentService);
        incident.setOrganization(organization);
        incident.setSource("MANUAL");
        incident.setLastSeenAt(Instant.now());
        incident = incidentRepository.save(incident);
    }

    @Test
    void protectedEndpointsRequireAValidToken() throws Exception {
        mockMvc.perform(get("/api/v1/services"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        mockMvc.perform(get("/api/v1/services").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRejectsBadCredentialsAndAcceptsValidOnes() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", engineer.getEmail(), "password", "Wrong!Password123"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", bearer(token(engineer.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ENGINEER"))
                .andExpect(jsonPath("$.email").value(engineer.getEmail()));
    }

    @Test
    void viewerIsReadOnly() throws Exception {
        String viewerToken = token(viewer.getEmail());

        mockMvc.perform(get("/api/v1/services").header("Authorization", bearer(viewerToken)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", bearer(viewerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", "forbidden-service",
                                "description", "should not exist",
                                "environment", "PRODUCTION",
                                "owningTeam", "Viewers"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCanCreateServicesAndValidationRejectsBlankNames() throws Exception {
        String adminToken = token(admin.getEmail());

        mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", "notification-service",
                                "description", "Delivery pipeline",
                                "environment", "PRODUCTION",
                                "owningTeam", "Messaging"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("notification-service"));

        mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "name", "  ",
                                "description", "invalid",
                                "environment", "PRODUCTION",
                                "owningTeam", "Messaging"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void incidentWorkflowEnforcesValidTransitions() throws Exception {
        String engineerToken = token(engineer.getEmail());

        MvcResult created = mockMvc.perform(post("/api/v1/incidents")
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "title", "New database outage",
                                "description", "Connections exhausted",
                                "severity", "HIGH",
                                "serviceId", paymentService.getId(),
                                "assigneeId", engineer.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.incident.status").value("OPEN"))
                .andReturn();

        long incidentId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("incident").path("id").asLong();

        mockMvc.perform(patch("/api/v1/incidents/{id}/status", incidentId)
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "INVESTIGATING", "note", "Looking into it"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incident.status").value("INVESTIGATING"));

        mockMvc.perform(patch("/api/v1/incidents/{id}/status", incidentId)
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "OPEN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        mockMvc.perform(patch("/api/v1/incidents/{id}/status", incidentId)
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "MITIGATING"))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/incidents/{id}/status", incidentId)
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("status", "RESOLVED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incident.status").value("RESOLVED"))
                .andExpect(jsonPath("$.incident.resolvedAt").isNotEmpty());
    }

    @Test
    void investigationProducesEvidenceAndTheApprovalWorkflowExecutesOnce() throws Exception {
        seedDiagnosticLogs();
        String engineerToken = token(engineer.getEmail());
        String adminToken = token(admin.getEmail());

        MvcResult investigated = mockMvc.perform(post("/api/v1/incidents/{id}/investigate", incident.getId())
                        .header("Authorization", bearer(engineerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.investigation.status").value("COMPLETED"))
                .andExpect(jsonPath("$.investigation.confidence").isNumber())
                .andExpect(jsonPath("$.hypotheses").isNotEmpty())
                .andExpect(jsonPath("$.recommendations").isNotEmpty())
                .andReturn();

        JsonNode investigation = objectMapper.readTree(investigated.getResponse().getContentAsString());
        long investigationId = investigation.path("investigation").path("id").asLong();
        assertThat(investigation.path("investigation").path("confidence").asInt()).isGreaterThanOrEqualTo(50);
        assertThat(investigation.path("hypotheses").get(0).path("evidence")).isNotEmpty();
        assertThat(investigation.path("recommendations").toString())
                .contains("SCALE_CONNECTION_POOL");

        MvcResult approvalCreated = mockMvc.perform(post("/api/v1/approvals")
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "investigationId", investigationId,
                                "actionKey", "SCALE_CONNECTION_POOL",
                                "justification", "Pool exhaustion is the primary hypothesis"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();

        long approvalId = objectMapper.readTree(approvalCreated.getResponse().getContentAsString())
                .path("id").asLong();

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId)
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("note", "self approval attempt"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/approvals/{id}/reject", approvalId)
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "self rejection attempt"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("note", "Approved after evidence review"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approval.status").value("APPROVED"))
                .andExpect(jsonPath("$.executions[0].status").value("SUCCEEDED"));

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("note", "duplicate"))))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/executions").header("Authorization", bearer(engineerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void incidentEvidenceAndServiceHealthHistoryAreExposed() throws Exception {
        seedDiagnosticLogs();
        String engineerToken = token(engineer.getEmail());

        mockMvc.perform(post("/api/v1/incidents/{id}/investigate", incident.getId())
                        .header("Authorization", bearer(engineerToken)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/incidents/{id}/evidence", incident.getId())
                        .header("Authorization", bearer(engineerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$[0].investigationId").isNumber())
                .andExpect(jsonPath("$[0].ruleKey").isNotEmpty())
                .andExpect(jsonPath("$[0].type").isNotEmpty())
                .andExpect(jsonPath("$[0].description").isNotEmpty())
                .andExpect(jsonPath("$[0].observedAt").isNotEmpty());

        seedMetricSamples();

        mockMvc.perform(get("/api/v1/services/{id}/health-history", paymentService.getId())
                        .header("Authorization", bearer(token(viewer.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceId").value(paymentService.getId()))
                .andExpect(jsonPath("$.windowHours").value(24))
                .andExpect(jsonPath("$.sampleCount").value(3))
                .andExpect(jsonPath("$.series.length()").value(2))
                .andExpect(jsonPath("$.series[0].metricName").value("cpu.usage"))
                .andExpect(jsonPath("$.series[0].points.length()").value(2));

        mockMvc.perform(get("/api/v1/services/{id}/health-history", paymentService.getId())
                        .header("Authorization", bearer(engineerToken))
                        .param("hours", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.windowHours").value(1))
                .andExpect(jsonPath("$.sampleCount").value(3));
    }

    @Test
    void highRiskApprovalsRequireAnAdministrator() throws Exception {
        seedDiagnosticLogs();
        String engineerToken = token(engineer.getEmail());
        String secondToken = token(secondEngineer.getEmail());
        String adminToken = token(admin.getEmail());

        MvcResult investigated = mockMvc.perform(post("/api/v1/incidents/{id}/investigate", incident.getId())
                        .header("Authorization", bearer(engineerToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode detail = objectMapper.readTree(investigated.getResponse().getContentAsString());
        long investigationId = detail.path("investigation").path("id").asLong();
        assertThat(detail.path("recommendations").toString()).contains("ROLLBACK_DEPLOYMENT");

        MvcResult approvalCreated = mockMvc.perform(post("/api/v1/approvals")
                        .header("Authorization", bearer(secondToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "investigationId", investigationId,
                                "actionKey", "ROLLBACK_DEPLOYMENT",
                                "justification", "Errors began after the release"))))
                .andExpect(status().isCreated())
                .andReturn();
        long approvalId = objectMapper.readTree(approvalCreated.getResponse().getContentAsString())
                .path("id").asLong();

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId)
                        .header("Authorization", bearer(engineerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("note", "engineer attempt"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADMIN_APPROVAL_REQUIRED"));

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("note", "rollback approved"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approval.status").value("APPROVED"));
    }

    @Test
    void auditLogsAreRestrictedToAdministrators() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(token(viewer.getEmail()))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(token(admin.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void dashboardUsesAggregatedBackendData() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", bearer(token(viewer.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalServices").value(1))
                .andExpect(jsonPath("$.activeIncidents").value(1))
                .andExpect(jsonPath("$.criticalIncidents").value(1));

        mockMvc.perform(get("/api/v1/dashboard/metrics")
                        .header("Authorization", bearer(token(viewer.getEmail()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.healthDistribution").isArray())
                .andExpect(jsonPath("$.incidentTrend.length()").value(14));
    }

    private void seedMetricSamples() {
        metric("cpu.usage", "percent", 62.5, 20);
        metric("cpu.usage", "percent", 88.1, 10);
        metric("latency.p95", "ms", 1450, 5);
    }

    private void metric(String name, String unit, double value, long minutesAgo) {
        MetricSample sample = new MetricSample();
        sample.setOrganization(organization);
        sample.setService(paymentService);
        sample.setMetricName(name);
        sample.setMetricType("GAUGE");
        sample.setUnit(unit);
        sample.setValue(value);
        sample.setOccurredAt(Instant.now().minus(minutesAgo, ChronoUnit.MINUTES));
        metricSampleRepository.save(sample);
    }

    private void seedDiagnosticLogs() {
        List<ApplicationLog> logs = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            logs.add(log("HikariPool-1 - Connection is not available, request timed out",
                    "DATABASE_CONNECTION_TIMEOUT", 500, 30000, "req-db-" + index));
        }
        for (int index = 0; index < 5; index++) {
            logs.add(log("POST /api/v1/payments returned 500",
                    "HTTP_5XX", 500, 1800, "req-http-" + index));
        }
        for (int index = 0; index < 3; index++) {
            logs.add(log("Authorisation completed after retry",
                    "INFO", 200, 3200, "req-slow-" + index));
        }
        logRepository.saveAll(logs);
    }

    private ApplicationLog log(String message, String eventType, int httpStatus, int latencyMs, String requestId) {
        ApplicationLog log = new ApplicationLog();
        log.setOrganization(organization);
        log.setService(paymentService);
        log.setIncident(incident);
        log.setOccurredAt(Instant.now().minus(10, ChronoUnit.MINUTES));
        log.setSeverity(httpStatus >= 500 ? LogSeverity.ERROR : LogSeverity.INFO);
        log.setMessage(message);
        log.setEventType(eventType);
        log.setHttpStatus(httpStatus);
        log.setLatencyMs(latencyMs);
        log.setRequestId(requestId);
        log.setLogger("com.opspilot.test");
        return log;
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

    private User user(String email, String fullName, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setFullName(fullName);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setRole(role);
        user.setActive(true);
        user.setOrganization(organization);
        User saved = userRepository.save(user);
        OrganizationMember member = new OrganizationMember();
        member.setOrganization(organization);
        member.setUser(saved);
        member.setRole(role);
        member.setStatus(com.opspilot.domain.enums.MembershipStatus.ACTIVE);
        organizationMemberRepository.save(member);
        return saved;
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
