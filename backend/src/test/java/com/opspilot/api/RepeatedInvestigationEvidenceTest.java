package com.opspilot.api;

import com.opspilot.domain.Incident;
import com.opspilot.domain.Investigation;
import com.opspilot.domain.InvestigationEvidence;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.EvidenceType;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.InvestigationStatus;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.InvestigationEvidenceRepository;
import com.opspilot.repository.InvestigationRepository;
import com.opspilot.repository.OrganizationMemberRepository;
import com.opspilot.repository.OrganizationRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.service.InvestigationService;
import com.opspilot.security.SecurityUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression cover for audit finding F4: four runs on INC-1007 reported 20
 * signals for five real facts. Repeated runs must keep their history but the
 * incident view must count each stored fact only once.
 */
@SpringBootTest
@ActiveProfiles("test")
class RepeatedInvestigationEvidenceTest {

    @Autowired
    private InvestigationService investigationService;
    @Autowired
    private InvestigationRepository investigationRepository;
    @Autowired
    private InvestigationEvidenceRepository evidenceRepository;
    @Autowired
    private IncidentRepository incidentRepository;
    @Autowired
    private ServiceRepository serviceRepository;
    @Autowired
    private OrganizationRepository organizationRepository;
    @Autowired
    private OrganizationMemberRepository memberRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void repeatedRunsReportEachFactOnceAndKeepEveryRun() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization organization = organization("Dedupe Org " + suffix, "dedupe-" + suffix);
        User engineer = user("dedupe-" + suffix + "@acme.dev", organization);
        authenticate(engineer);
        MonitoredService service = service("dedupe-service-" + suffix, organization);
        Incident incident = incident("DEDUPE-" + suffix, service, organization);

        // Two runs observe the same five facts; the second run adds one new fact.
        Investigation first = investigation(incident, engineer, Instant.now().minusSeconds(120));
        for (int i = 1; i <= 5; i++) {
            evidenceRepository.save(evidence(first, "RULE-" + i, "log-" + i, 80 - i));
        }
        // Log-pattern evidence has no reference id in production; its description is
        // the stable identity of the fact.
        evidenceRepository.save(evidence(first, "PATTERN", null, 50));

        Investigation second = investigation(incident, engineer, Instant.now().minusSeconds(30));
        for (int i = 1; i <= 5; i++) {
            evidenceRepository.save(evidence(second, "RULE-" + i, "log-" + i, 80 - i));
        }
        evidenceRepository.save(evidence(second, "PATTERN", null, 50));
        evidenceRepository.save(evidence(second, "RULE-NEW", "metric-new", 55));

        List<com.opspilot.api.dto.InvestigationDtos.IncidentEvidenceView> unique =
                investigationService.evidenceForIncident(incident.getId());

        assertThat(unique).hasSize(7);
        assertThat(unique).filteredOn(view -> view.ruleKey().equals("PATTERN"))
                .singleElement()
                .satisfies(view -> assertThat(view.occurrenceCount()).isEqualTo(2));
        assertThat(unique).filteredOn(view -> view.referenceId() != null && view.referenceId().startsWith("log-"))
                .hasSize(5)
                .allSatisfy(view -> assertThat(view.occurrenceCount()).isEqualTo(2));
        assertThat(unique).filteredOn(view -> "metric-new".equals(view.referenceId()))
                .singleElement()
                .satisfies(view -> assertThat(view.occurrenceCount()).isEqualTo(1));

        // History is preserved: both runs and all eleven evidence rows still exist.
        assertThat(investigationRepository.countByIncident_Id(incident.getId())).isEqualTo(2);
        assertThat(evidenceRepository.findByInvestigation_Incident_IdOrderByWeightDescCreatedAtDesc(
                incident.getId())).hasSize(13);
    }

    @Test
    void distinctFactsWithTheSameRuleAreNotCollapsed() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Organization organization = organization("Distinct Org " + suffix, "distinct-" + suffix);
        User engineer = user("distinct-" + suffix + "@acme.dev", organization);
        authenticate(engineer);
        MonitoredService service = service("distinct-service-" + suffix, organization);
        Incident incident = incident("DISTINCT-" + suffix, service, organization);

        Investigation run = investigation(incident, engineer, Instant.now());
        evidenceRepository.save(evidence(run, "ERROR_RATE", "log-a", 70));
        evidenceRepository.save(evidence(run, "ERROR_RATE", "log-b", 65));

        List<com.opspilot.api.dto.InvestigationDtos.IncidentEvidenceView> unique =
                investigationService.evidenceForIncident(incident.getId());

        assertThat(unique).hasSize(2);
        assertThat(unique).allSatisfy(view -> assertThat(view.occurrenceCount()).isEqualTo(1));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /** The service resolves the tenant from the principal, exactly as in a real request. */
    private void authenticate(User user) {
        SecurityUser principal = SecurityUser.from(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    // ---------------------------------------------------------------- fixtures

    private Organization organization(String name, String slug) {
        Organization entity = new Organization();
        entity.setName(name);
        entity.setSlug(slug);
        return organizationRepository.save(entity);
    }

    private User user(String email, Organization organization) {
        User entity = new User();
        entity.setEmail(email);
        entity.setFullName("Dedupe Engineer");
        entity.setPasswordHash(passwordEncoder.encode("Testing!12345"));
        entity.setRole(Role.ENGINEER);
        entity.setActive(true);
        entity.setOrganization(organization);
        entity = userRepository.save(entity);

        OrganizationMember membership = new OrganizationMember();
        membership.setOrganization(organization);
        membership.setUser(entity);
        membership.setRole(Role.ENGINEER);
        membership.setStatus(MembershipStatus.ACTIVE);
        memberRepository.save(membership);
        return entity;
    }

    private MonitoredService service(String name, Organization organization) {
        MonitoredService entity = new MonitoredService();
        entity.setOrganization(organization);
        entity.setName(name);
        entity.setDescription("Dedupe fixture service");
        entity.setEnvironment(ServiceEnvironment.PRODUCTION);
        entity.setOwningTeam("Platform");
        return serviceRepository.save(entity);
    }

    private Incident incident(String reference, MonitoredService service, Organization organization) {
        Incident entity = new Incident();
        entity.setReference(reference);
        entity.setTitle("Repeated run fixture");
        entity.setDescription("Fixture incident for evidence dedupe.");
        entity.setSeverity(IncidentSeverity.HIGH);
        entity.setStatus(IncidentStatus.OPEN);
        entity.setService(service);
        entity.setOrganization(organization);
        entity.setSource("MANUAL");
        entity.setLastSeenAt(Instant.now());
        return incidentRepository.save(entity);
    }

    private Investigation investigation(Incident incident, User engineer, Instant startedAt) {
        Investigation entity = new Investigation();
        entity.setIncident(incident);
        entity.setInitiatedBy(engineer);
        entity.setStatus(InvestigationStatus.COMPLETED);
        entity.setEngine("rule-engine");
        entity.setConfidence(72);
        entity.setSummary("Repeatable fixture investigation.");
        entity.setStartedAt(startedAt);
        entity.setCompletedAt(startedAt.plusSeconds(2));
        entity.setDurationMs(2000L);
        return investigationRepository.save(entity);
    }

    private InvestigationEvidence evidence(Investigation investigation, String ruleKey, String referenceId, int weight) {
        InvestigationEvidence entity = new InvestigationEvidence();
        entity.setInvestigation(investigation);
        entity.setRuleKey(ruleKey);
        entity.setEvidenceType(EvidenceType.LOG_PATTERN);
        entity.setSource("dedupe-fixture");
        entity.setDescription("Observation " + referenceId + " for " + ruleKey);
        entity.setWeight(weight);
        entity.setHypothesisConfidence(60);
        entity.setReferenceId(referenceId);
        return entity;
    }
}
