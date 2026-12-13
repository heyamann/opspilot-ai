package com.opspilot.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.Incident;
import com.opspilot.domain.Investigation;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.InvestigationStatus;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.RiskLevel;
import com.opspilot.domain.enums.Role;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.investigation.ActionCatalog;
import com.opspilot.repository.ActionExecutionRepository;
import com.opspilot.repository.ApprovalRequestRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.InvestigationRepository;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Workflow and security coverage that needs the real persistence layer:
 * HIGH risk approvals, expiry, two approvers racing, and tenant isolation of
 * approvals/executions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApprovalWorkflowIntegrationTest {

    private static final String PASSWORD = "Workflow!12345";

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
    private InvestigationRepository investigationRepository;
    @Autowired
    private ApprovalRequestRepository approvalRepository;
    @Autowired
    private ActionExecutionRepository executionRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private Organization organization;
    private User requester;
    private User engineer;
    private User admin;
    private User secondAdmin;
    private Incident incident;
    private Investigation investigation;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM action_executions");
        jdbcTemplate.update("DELETE FROM approval_requests");
        jdbcTemplate.update("DELETE FROM investigation_recommendations");
        jdbcTemplate.update("DELETE FROM investigation_evidence");
        jdbcTemplate.update("DELETE FROM investigations");
        jdbcTemplate.update("DELETE FROM incident_comments");
        jdbcTemplate.update("DELETE FROM incident_events");
        jdbcTemplate.update("DELETE FROM telemetry_events");
        jdbcTemplate.update("DELETE FROM metric_samples");
        jdbcTemplate.update("DELETE FROM application_logs");
        jdbcTemplate.update("DELETE FROM ingestion_credentials");
        jdbcTemplate.update("DELETE FROM incidents");
        jdbcTemplate.update("DELETE FROM audit_logs");
        jdbcTemplate.update("DELETE FROM organization_invitations");
        jdbcTemplate.update("DELETE FROM organization_members");
        jdbcTemplate.update("DELETE FROM services");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM organizations");

        organization = organization("Workflow Corp", "workflow-corp");

        requester = user("requester@workflow.dev", Role.ENGINEER, organization);
        engineer = user("engineer@workflow.dev", Role.ENGINEER, organization);
        admin = user("admin@workflow.dev", Role.ADMIN, organization);
        secondAdmin = user("admin2@workflow.dev", Role.ADMIN, organization);

        MonitoredService service = new MonitoredService();
        service.setName("payment-service");
        service.setDescription("workflow target");
        service.setEnvironment(ServiceEnvironment.PRODUCTION);
        service.setOwningTeam("Payments");
        service.setHealthStatus(HealthStatus.DEGRADED);
        service.setOrganization(organization);
        service = serviceRepository.save(service);

        incident = new Incident();
        incident.setReference("INC-9001");
        incident.setTitle("Payment latency");
        incident.setDescription("Latency spike on payment-service");
        incident.setSeverity(IncidentSeverity.HIGH);
        incident.setStatus(IncidentStatus.OPEN);
        incident.setService(service);
        incident.setOrganization(organization);
        incident.setSource("MANUAL");
        incident = incidentRepository.save(incident);

        investigation = new Investigation();
        investigation.setIncident(incident);
        investigation.setInitiatedBy(requester);
        investigation.setStatus(InvestigationStatus.COMPLETED);
        investigation.setEngine("RULE_BASED_V1");
        investigation.setConfidence(72);
        investigation.setSummary("Primary hypothesis: elevated latency.");
        investigation.setStartedAt(Instant.now().minus(10, ChronoUnit.MINUTES));
        investigation.setCompletedAt(Instant.now().minus(9, ChronoUnit.MINUTES));
        investigation.setDurationMs(1200L);
        investigation = investigationRepository.save(investigation);
    }

    @Test
    void highRiskApprovalRequiresAnAdministrator() throws Exception {
        ApprovalRequest approval = approval(
                RiskLevel.HIGH, ActionCatalog.ROLLBACK_DEPLOYMENT, Instant.now().plus(1, ChronoUnit.HOURS));

        // An engineer cannot approve a HIGH risk action, even when independent.
        mockMvc.perform(post("/api/v1/approvals/" + approval.getId() + "/approve")
                        .header("Authorization", bearer(token(engineer.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADMIN_APPROVAL_REQUIRED"));

        assertThat(executionRepository.count()).isZero();
        assertThat(approvalRepository.findById(approval.getId()).orElseThrow().getStatus())
                .isEqualTo(ApprovalStatus.PENDING);

        // An administrator can complete it, producing exactly one simulated execution.
        mockMvc.perform(post("/api/v1/approvals/" + approval.getId() + "/approve")
                        .header("Authorization", bearer(token(admin.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("note", "admin approved high risk"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approval.status").value("APPROVED"))
                .andExpect(jsonPath("$.approval.executionStatus").value("SUCCEEDED"));

        assertThat(executionRepository.count()).isEqualTo(1);
        assertThat(executionRepository.findAll().get(0).getActionKey())
                .isEqualTo(ActionCatalog.ROLLBACK_DEPLOYMENT);
    }

    @Test
    void expiredApprovalIsRejectedAndPersistedAsExpired() throws Exception {
        ApprovalRequest expired = approval(
                RiskLevel.MEDIUM, ActionCatalog.RESTART_SERVICE, Instant.now().minus(5, ChronoUnit.MINUTES));

        mockMvc.perform(post("/api/v1/approvals/" + expired.getId() + "/approve")
                        .header("Authorization", bearer(token(admin.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPROVAL_EXPIRED"));

        assertThat(executionRepository.count()).isZero();

        // Listing approvals evaluates expiry lazily and persists the transition.
        mockMvc.perform(get("/api/v1/approvals").header("Authorization", bearer(token(admin.getEmail()))))
                .andExpect(status().isOk());
        assertThat(approvalRepository.findById(expired.getId()).orElseThrow().getStatus())
                .isEqualTo(ApprovalStatus.EXPIRED);
    }

    @Test
    void twoApproversRacingProduceExactlyOneExecution() throws Exception {
        ApprovalRequest approval = approval(
                RiskLevel.MEDIUM, ActionCatalog.SCALE_CONNECTION_POOL, Instant.now().plus(1, ChronoUnit.HOURS));
        String firstToken = token(admin.getEmail());
        String secondToken = token(secondAdmin.getEmail());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = List.of(
                    pool.submit(() -> approve(approval.getId(), firstToken, start)),
                    pool.submit(() -> approve(approval.getId(), secondToken, start)));
            start.countDown();

            List<Integer> statuses = futures.stream().map(future -> {
                try {
                    return future.get(20, TimeUnit.SECONDS);
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            }).collect(Collectors.toList());

            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }

        assertThat(executionRepository.count()).isEqualTo(1);
        assertThat(approvalRepository.findById(approval.getId()).orElseThrow().getStatus())
                .isEqualTo(ApprovalStatus.APPROVED);
    }

    @Test
    void approvalsAndExecutionsAreIsolatedBetweenOrganizations() throws Exception {
        ApprovalRequest approval = approval(
                RiskLevel.MEDIUM, ActionCatalog.SCALE_CONNECTION_POOL, Instant.now().plus(1, ChronoUnit.HOURS));

        mockMvc.perform(post("/api/v1/approvals/" + approval.getId() + "/approve")
                        .header("Authorization", bearer(token(admin.getEmail())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        long executionId = executionRepository.findAll().get(0).getId();

        Organization other = organization("Other Corp", "other-corp");
        User outsider = user("outsider@other.dev", Role.ADMIN, other);
        String outsiderToken = token(outsider.getEmail());

        mockMvc.perform(get("/api/v1/approvals/" + approval.getId())
                        .header("Authorization", bearer(outsiderToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/executions/" + executionId)
                        .header("Authorization", bearer(outsiderToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/approvals").header("Authorization", bearer(outsiderToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/executions").header("Authorization", bearer(outsiderToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // ------------------------------------------------------------------ helpers

    private int approve(Long approvalId, String token, CountDownLatch start) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        return mockMvc.perform(post("/api/v1/approvals/" + approvalId + "/approve")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private ApprovalRequest approval(RiskLevel risk, String actionKey, Instant expiresAt) {
        ApprovalRequest approval = new ApprovalRequest();
        approval.setInvestigation(investigation);
        approval.setIncident(incident);
        approval.setRequestedBy(requester);
        approval.setActionKey(actionKey);
        approval.setActionLabel(actionKey.replace('_', ' ').toLowerCase());
        approval.setRiskLevel(risk);
        approval.setStatus(ApprovalStatus.PENDING);
        approval.setRequestedAt(Instant.now().minus(15, ChronoUnit.MINUTES));
        approval.setExpiresAt(expiresAt);
        return approvalRepository.save(approval);
    }

    private Organization organization(String name, String slug) {
        Organization created = new Organization();
        created.setName(name);
        created.setSlug(slug);
        return organizationRepository.save(created);
    }

    private User user(String email, Role role, Organization org) {
        User created = new User();
        created.setEmail(email);
        created.setFullName(role == Role.ADMIN ? "Admin User" : "Engineer User");
        created.setPasswordHash(passwordEncoder.encode(PASSWORD));
        created.setRole(role);
        created.setActive(true);
        created.setOrganization(org);
        created = userRepository.save(created);

        OrganizationMember member = new OrganizationMember();
        member.setOrganization(org);
        member.setUser(created);
        member.setRole(role);
        member.setStatus(MembershipStatus.ACTIVE);
        memberRepository.save(member);
        return created;
    }

    private String token(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
