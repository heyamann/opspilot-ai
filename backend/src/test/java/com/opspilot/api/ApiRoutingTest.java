package com.opspilot.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regression coverage for the routing/error-handling contract:
 * unknown API paths are 404 (never 500 and never masked by a 401), unsupported
 * methods are 405 with an Allow header, and no internal exception detail leaks.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiRoutingTest {

    private static final String PASSWORD = "Routing!12345";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @org.springframework.beans.factory.annotation.Value("${opspilot.bootstrap.token}")
    private String bootstrapToken;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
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
        jdbcTemplate.update("DELETE FROM service_dependencies");
        jdbcTemplate.update("DELETE FROM services");
        jdbcTemplate.update("DELETE FROM audit_logs");
        jdbcTemplate.update("DELETE FROM organization_invitations");
        jdbcTemplate.update("DELETE FROM organization_members");
        jdbcTemplate.update("DELETE FROM users");
        jdbcTemplate.update("DELETE FROM organizations");

        MvcResult registered = mockMvc.perform(post("/api/v1/auth/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "router@opspilot.dev",
                                "fullName", "Routing Admin",
                                "password", PASSWORD,
                                "organizationName", "Routing Corp",
                                "bootstrapToken", bootstrapToken))))
                .andExpect(status().isCreated())
                .andReturn();
        token = objectMapper.readTree(registered.getResponse().getContentAsString())
                .path("accessToken").asText();
    }

    @Test
    void unknownApiRouteReturns404Json() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/does-not-exist")
                        .header("Authorization", bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("API_NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/v1/does-not-exist"))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        // No stack traces, SQL, class names or other internal detail.
        assertThat(body).doesNotContain("Exception", "at com.opspilot", "SQL", "org.springframework");
        JsonNode json = objectMapper.readTree(body);
        assertThat(json.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("timestamp", "status", "code", "message", "path", "details", "requestId");
    }

    @Test
    void unknownApiRouteIs404EvenWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("API_NOT_FOUND"));
    }

    @Test
    void knownRouteWithoutAuthenticationStillReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/incidents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void trailingSlashRouteReturns404NotServerError() throws Exception {
        mockMvc.perform(get("/api/v1/approvals/").header("Authorization", bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("API_NOT_FOUND"));
    }

    @Test
    void malformedPathsNeverProduceServerErrors() throws Exception {
        // The servlet container collapses duplicate slashes before routing, so this
        // must still resolve to the list endpoint - never a 500.
        mockMvc.perform(get("/api/v1//incidents").header("Authorization", bearer()))
                .andExpect(status().isOk());

        // An unparsable path variable is a client error with the standard JSON shape.
        mockMvc.perform(get("/api/v1/incidents/not-a-number").header("Authorization", bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void unsupportedMethodOnIncidentCollectionReturns405WithAllowHeader() throws Exception {
        mockMvc.perform(delete("/api/v1/incidents").header("Authorization", bearer()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("POST")))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.path").value("/api/v1/incidents"));
    }

    @Test
    void unsupportedMethodReturns405WithAllowHeader() throws Exception {
        mockMvc.perform(post("/api/v1/incidents/1")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void unsupportedMethodOnPublicRouteReturns405() throws Exception {
        mockMvc.perform(post("/api/v1/health"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void nonApiPathsAreNotClaimedByTheApiFilter() throws Exception {
        // Static/SPA paths are outside the API contract and must not be turned into
        // API_NOT_FOUND responses by the routing filter. Documentation paths are
        // ADMIN-only, so an anonymous caller is rejected by security (401), never
        // told the route is missing.
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isUnauthorized());
    }

    private String bearer() {
        return "Bearer " + token;
    }
}
