package com.opspilot.api;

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
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Documentation explicitly enabled (local development): anonymous callers are
 * rejected, non-admins are forbidden, and only an ADMIN can read the spec.
 */
@SpringBootTest(properties = {
        "opspilot.api-docs.enabled=true",
        "springdoc.api-docs.enabled=true",
        "springdoc.swagger-ui.enabled=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiDocsEnabledTest {

    private static final String PASSWORD = "Testing!12345";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OrganizationRepository organizationRepository;
    @Autowired
    private OrganizationMemberRepository memberRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private String adminToken;
    private String viewerToken;

    @BeforeEach
    void setUp() throws Exception {
        organizationRepository.findBySlugIgnoreCase("docs-org").ifPresent(existing -> {
            memberRepository.deleteAll();
            userRepository.deleteAll();
            organizationRepository.delete(existing);
        });
        Organization organization = new Organization();
        organization.setName("Docs Org");
        organization.setSlug("docs-org");
        organization = organizationRepository.save(organization);

        user("docs-admin@acme.dev", "Docs Admin", Role.ADMIN, organization);
        user("docs-viewer@acme.dev", "Docs Viewer", Role.VIEWER, organization);
        adminToken = login("docs-admin@acme.dev");
        viewerToken = login("docs-viewer@acme.dev");
    }

    @Test
    void onlyAdministratorsCanReadTheSpecification() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/v3/api-docs").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login']").exists());
    }

    @Test
    void onlyAdministratorsCanOpenSwaggerUi() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html").header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());
    }

    private void user(String email, String fullName, Role role, Organization organization) {
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            return;
        }
        User entity = new User();
        entity.setEmail(email);
        entity.setFullName(fullName);
        entity.setPasswordHash(passwordEncoder.encode(PASSWORD));
        entity.setRole(role);
        entity.setActive(true);
        entity.setOrganization(organization);
        entity = userRepository.save(entity);

        OrganizationMember membership = new OrganizationMember();
        membership.setOrganization(organization);
        membership.setUser(entity);
        membership.setRole(role);
        membership.setStatus(MembershipStatus.ACTIVE);
        memberRepository.save(membership);
    }

    private String login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("accessToken").asText();
    }
}
