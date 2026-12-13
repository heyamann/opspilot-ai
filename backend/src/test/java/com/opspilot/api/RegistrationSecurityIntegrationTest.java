package com.opspilot.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.OrganizationMemberRepository;
import com.opspilot.repository.OrganizationRepository;
import com.opspilot.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Covers the registration hardening from the product readiness audit:
 * invitation-only sign-up, one-time bootstrap, and the rule that a new account
 * can never choose its own organization or role.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RegistrationSecurityIntegrationTest {

    private static final String PASSWORD = "Testing!12345";
    private static final String INVITE_PASSWORD = "Invited!12345";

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
    private PasswordEncoder passwordEncoder;
    @Value("${opspilot.bootstrap.token}")
    private String bootstrapToken;

    private Organization organization;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        clearDatabase();
        organization = organization("Acme Reliability", "acme-reliability");
        User admin = user("admin@acme.dev", "Acme Admin", Role.ADMIN, organization);
        adminToken = login(admin.getEmail(), PASSWORD);
    }

    @Test
    void anonymousRegistrationWithoutInvitationIsRejected() throws Exception {
        long usersBefore = count("users");
        long organizationsBefore = count("organizations");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "intruder@evil.dev",
                                "fullName", "Intruder",
                                "password", INVITE_PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REGISTRATION_REQUIRES_INVITATION"));

        assertThat(count("users")).isEqualTo(usersBefore);
        assertThat(count("organizations")).isEqualTo(organizationsBefore);
        assertThat(userRepository.findByEmailIgnoreCase("intruder@evil.dev")).isEmpty();
    }

    @Test
    void bootstrapIsRefusedOnceAnAccountExists() throws Exception {
        mockMvc.perform(post("/api/v1/auth/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "second-admin@acme.dev",
                                "fullName", "Second Admin",
                                "password", INVITE_PASSWORD,
                                "organizationName", "Second Tenant",
                                "bootstrapToken", bootstrapToken))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOTSTRAP_ALREADY_COMPLETED"));

        assertThat(count("organizations")).isEqualTo(1);
        assertThat(userRepository.findByEmailIgnoreCase("second-admin@acme.dev")).isEmpty();
    }

    @Test
    void bootstrapRejectsAnInvalidTokenEvenOnAnEmptyInstallation() throws Exception {
        clearDatabase();

        mockMvc.perform(post("/api/v1/auth/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "first-admin@acme.dev",
                                "fullName", "First Admin",
                                "password", INVITE_PASSWORD,
                                "organizationName", "First Tenant",
                                "bootstrapToken", "wrong-token-that-is-long-enough-000000"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("BOOTSTRAP_TOKEN_INVALID"));

        assertThat(count("users")).isZero();
        assertThat(count("organizations")).isZero();
    }

    @Test
    void bootstrapCreatesTheFirstAdminExactlyOnce() throws Exception {
        clearDatabase();

        MvcResult created = mockMvc.perform(post("/api/v1/auth/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "first-admin@acme.dev",
                                "fullName", "First Admin",
                                "password", INVITE_PASSWORD,
                                "organizationName", "First Tenant",
                                "bootstrapToken", bootstrapToken))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andReturn();

        assertThat(created.getResponse().getContentAsString()).contains("accessToken");
        assertThat(count("organizations")).isEqualTo(1);
        assertThat(count("organization_invitations")).isZero();
        Long bootstrapOrganization = jdbcTemplate.queryForObject(
                "SELECT organization_id FROM audit_logs WHERE action = 'BOOTSTRAP_ADMIN_CREATED'", Long.class);
        assertThat(bootstrapOrganization).isEqualTo(
                jdbcTemplate.queryForObject("SELECT id FROM organizations", Long.class));

        mockMvc.perform(post("/api/v1/auth/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "another-admin@acme.dev",
                                "fullName", "Another Admin",
                                "password", INVITE_PASSWORD,
                                "organizationName", "Another Tenant",
                                "bootstrapToken", bootstrapToken))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOTSTRAP_ALREADY_COMPLETED"));

        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void registrationStatusReportsBootstrapAvailability() throws Exception {
        mockMvc.perform(get("/api/v1/auth/registration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bootstrapAvailable").value(false))
                .andExpect(jsonPath("$.invitationRequired").value(true));

        clearDatabase();

        mockMvc.perform(get("/api/v1/auth/registration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bootstrapAvailable").value(true))
                .andExpect(jsonPath("$.invitationRequired").value(true));
    }

    @Test
    void invitedUserJoinsWithTheInvitedRoleAndCannotEscalate() throws Exception {
        String token = invite("new-viewer@acme.dev", "VIEWER");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "new-viewer@acme.dev",
                                "fullName", "New Viewer",
                                "password", INVITE_PASSWORD,
                                "invitationToken", token))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("VIEWER"))
                .andExpect(jsonPath("$.user.organizationId").value(organization.getId()));

        User invited = userRepository.findByEmailIgnoreCase("new-viewer@acme.dev").orElseThrow();
        assertThat(invited.getRole()).isEqualTo(Role.VIEWER);
        Long registrationOrganization = jdbcTemplate.queryForObject(
                "SELECT organization_id FROM audit_logs WHERE action = 'USER_REGISTERED' AND entity_id = ?",
                Long.class, String.valueOf(invited.getId()));
        assertThat(registrationOrganization).isEqualTo(organization.getId());
        assertThat(memberRepository.findByOrganization_IdAndUser_Id(organization.getId(), invited.getId())
                .orElseThrow().getRole())
                .isEqualTo(Role.VIEWER);

        String viewerToken = login("new-viewer@acme.dev", INVITE_PASSWORD);
        // A newly invited member cannot create a second tenant or invite anyone.
        mockMvc.perform(post("/api/v1/organizations")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "Viewer Tenant"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/organizations/invitations")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "friend@acme.dev", "role", "ADMIN"))))
                .andExpect(status().isForbidden());

        assertThat(count("organizations")).isEqualTo(1);
        assertThat(count("users")).isEqualTo(2);
    }

    @Test
    void invitationIsSingleUseAndEmailBound() throws Exception {
        String token = invite("bound@acme.dev", "ENGINEER");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "someone-else@acme.dev",
                                "fullName", "Someone Else",
                                "password", INVITE_PASSWORD,
                                "invitationToken", token))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVITATION_EMAIL_MISMATCH"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "bound@acme.dev",
                                "fullName", "Bound Engineer",
                                "password", INVITE_PASSWORD,
                                "invitationToken", token))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.role").value("ENGINEER"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "reuse@acme.dev",
                                "fullName", "Reuse Attempt",
                                "password", INVITE_PASSWORD,
                                "invitationToken", token))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITATION_ALREADY_USED"));

        assertThat(count("users")).isEqualTo(2);
    }

    @Test
    void revokedAndExpiredInvitationsAreRejected() throws Exception {
        String revokedToken = invite("revoked@acme.dev", "VIEWER");
        Long revokedId = jdbcTemplate.queryForObject(
                "SELECT id FROM organization_invitations WHERE email = 'revoked@acme.dev'", Long.class);
        mockMvc.perform(delete("/api/v1/organizations/invitations/" + revokedId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revoked").value(true));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "revoked@acme.dev",
                                "fullName", "Revoked User",
                                "password", INVITE_PASSWORD,
                                "invitationToken", revokedToken))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVITATION_REVOKED"));

        String expiredToken = invite("expired@acme.dev", "VIEWER");
        jdbcTemplate.update("UPDATE organization_invitations SET expires_at = ? WHERE email = 'expired@acme.dev'",
                java.sql.Timestamp.from(Instant.now().minus(1, ChronoUnit.HOURS)));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", "expired@acme.dev",
                                "fullName", "Expired User",
                                "password", INVITE_PASSWORD,
                                "invitationToken", expiredToken))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVITATION_EXPIRED"));

        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void administratorCanListInvitationsAndDuplicatePendingIsRefused() throws Exception {
        invite("listed@acme.dev", "VIEWER");

        mockMvc.perform(post("/api/v1/organizations/invitations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "listed@acme.dev", "role", "VIEWER"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITATION_ALREADY_PENDING"));

        mockMvc.perform(get("/api/v1/organizations/invitations")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].email").value("listed@acme.dev"))
                .andExpect(jsonPath("$[0].role").value("VIEWER"))
                .andExpect(jsonPath("$[0].accepted").value(false))
                .andExpect(jsonPath("$[0].revoked").value(false))
                .andExpect(jsonPath("$[0].expired").value(false));

        // The raw token is never persisted, so listing cannot leak it.
        String storedHashes = jdbcTemplate.queryForObject(
                "SELECT string_agg(token_hash, ',') FROM organization_invitations", String.class);
        assertThat(storedHashes).doesNotContain("invite=");
    }

    @Test
    void invitationsAreScopedToTheAdministratorsOrganization() throws Exception {
        Organization other = organization("Other Org", "other-org");
        User otherAdmin = user("admin@other.dev", "Other Admin", Role.ADMIN, other);
        String otherToken = login(otherAdmin.getEmail(), PASSWORD);

        invite("scoped@acme.dev", "VIEWER");
        Long invitationId = jdbcTemplate.queryForObject(
                "SELECT id FROM organization_invitations WHERE email = 'scoped@acme.dev'", Long.class);

        mockMvc.perform(delete("/api/v1/organizations/invitations/" + invitationId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/organizations/invitations")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------------------------------------------------------------- fixtures

    private String invite(String email, String role) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/organizations/invitations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "role", role))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isString())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.path("token").asText();
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("accessToken").asText();
    }

    private Organization organization(String name, String slug) {
        Organization entity = new Organization();
        entity.setName(name);
        entity.setSlug(slug);
        return organizationRepository.save(entity);
    }

    private User user(String email, String fullName, Role role, Organization org) {
        User entity = new User();
        entity.setEmail(email);
        entity.setFullName(fullName);
        entity.setPasswordHash(passwordEncoder.encode(PASSWORD));
        entity.setRole(role);
        entity.setActive(true);
        entity.setOrganization(org);
        entity = userRepository.save(entity);

        OrganizationMember membership = new OrganizationMember();
        membership.setOrganization(org);
        membership.setUser(entity);
        membership.setRole(role);
        membership.setStatus(MembershipStatus.ACTIVE);
        memberRepository.save(membership);
        return entity;
    }

    private long count(String table) {
        Long value = jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class);
        return value == null ? 0 : value;
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private void clearDatabase() {
        List<String> statements = new ArrayList<>(List.of(
                "DELETE FROM action_executions",
                "DELETE FROM approval_requests",
                "DELETE FROM investigation_recommendations",
                "DELETE FROM investigation_evidence",
                "DELETE FROM investigations",
                "DELETE FROM incident_comments",
                "DELETE FROM incident_events",
                "DELETE FROM metric_samples",
                "DELETE FROM telemetry_events",
                "DELETE FROM application_logs",
                "DELETE FROM ingestion_credentials",
                "DELETE FROM service_dependencies",
                "DELETE FROM incidents",
                "DELETE FROM services",
                "DELETE FROM organization_invitations",
                "DELETE FROM organization_members",
                "DELETE FROM audit_logs",
                "DELETE FROM users",
                "DELETE FROM organizations"));
        for (String statement : statements) {
            jdbcTemplate.update(statement);
        }
    }
}
