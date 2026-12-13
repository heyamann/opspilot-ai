package com.opspilot.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Routing contract against a real embedded servlet container. MockMvc can resolve
 * some routing errors itself, so a wrong-method request there never exercised the
 * container's error dispatch - which is exactly where the API used to answer 500.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiRoutingContainerTest {

    private static final String PASSWORD = "Router!Container2026";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.opspilot.repository.OrganizationRepository organizationRepository;

    @Autowired
    private com.opspilot.repository.UserRepository userRepository;

    @Autowired
    private com.opspilot.repository.OrganizationMemberRepository organizationMemberRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    private String token;

    @BeforeEach
    void createAdminAndSignIn() throws Exception {
        // Registration is invitation-only, and bootstrap can only run once per
        // installation. This container test just needs a valid principal, so the
        // fixture is created directly and then authenticated through the real API.
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        com.opspilot.domain.Organization organization = new com.opspilot.domain.Organization();
        organization.setName("Container Routing Corp " + suffix);
        organization.setSlug("container-routing-" + suffix);
        organization = organizationRepository.save(organization);

        com.opspilot.domain.User admin = new com.opspilot.domain.User();
        admin.setEmail("container-router-" + suffix + "@opspilot.dev");
        admin.setFullName("Container Router");
        admin.setPasswordHash(passwordEncoder.encode(PASSWORD));
        admin.setRole(com.opspilot.domain.enums.Role.ADMIN);
        admin.setActive(true);
        admin.setOrganization(organization);
        admin = userRepository.save(admin);

        com.opspilot.domain.OrganizationMember membership = new com.opspilot.domain.OrganizationMember();
        membership.setOrganization(organization);
        membership.setUser(admin);
        membership.setRole(com.opspilot.domain.enums.Role.ADMIN);
        membership.setStatus(com.opspilot.domain.enums.MembershipStatus.ACTIVE);
        organizationMemberRepository.save(membership);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = objectMapper.writeValueAsString(Map.of(
                "email", admin.getEmail(),
                "password", PASSWORD));
        ResponseEntity<String> response = restTemplate.postForEntity(
                "/api/v1/auth/login", new HttpEntity<>(body, headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        token = objectMapper.readTree(response.getBody()).path("accessToken").asText();
    }

    @Test
    void unknownPathReturns404EvenWithoutAuthentication() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity("/api/v1/definitely-not-here", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json(response)).containsEntry("code", "API_NOT_FOUND");
    }

    @Test
    void wrongMethodReturns405WithAllowHeaderInRealContainer() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        ResponseEntity<String> response = restTemplate.exchange(
                "/api/v1/incidents", HttpMethod.DELETE, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getHeaders().getFirst(HttpHeaders.ALLOW)).contains("POST");
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("status").asInt()).isEqualTo(405);
        assertThat(body.path("code").asText()).isEqualTo("METHOD_NOT_ALLOWED");
        // No internal detail may leak.
        assertThat(response.getBody()).doesNotContain("Exception").doesNotContain("org.springframework");
    }

    @Test
    void wrongMethodOnCollectionWithoutAuthenticationIsNotA500() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/api/v1/incidents", HttpMethod.DELETE, HttpEntity.EMPTY, String.class);

        assertThat(response.getStatusCode().is5xxServerError()).isFalse();
        assertThat(response.getStatusCode().value()).isIn(401, 405);
    }

    private Map<String, Object> json(ResponseEntity<String> response) throws Exception {
        return objectMapper.convertValue(objectMapper.readTree(response.getBody()), Map.class);
    }
}
