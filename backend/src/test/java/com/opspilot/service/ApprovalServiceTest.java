package com.opspilot.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.api.dto.ApprovalDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.Incident;
import com.opspilot.domain.Investigation;
import com.opspilot.domain.MonitoredService;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.domain.enums.RiskLevel;
import com.opspilot.domain.enums.Role;
import com.opspilot.investigation.ActionCatalog;
import com.opspilot.repository.ApprovalRequestRepository;
import com.opspilot.repository.InvestigationRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.SecurityUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApprovalServiceTest {

    @Mock
    private ApprovalRequestRepository approvalRepository;
    @Mock
    private InvestigationRepository investigationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ExecutionService executionService;
    @Mock
    private ApprovalExpiryService expiryService;
    @Mock
    private ApprovalMapper approvalMapper;
    @Mock
    private AuditService auditService;
    @Mock
    private com.opspilot.security.TenantContext tenantContext;

    private ApprovalService approvalService;
    private User requester;
    private User admin;
    private Investigation investigation;
    private Incident incident;

    @BeforeEach
    void setUp() {
        approvalService = new ApprovalService(
                approvalRepository,
                investigationRepository,
                userRepository,
                new ActionCatalog(),
                executionService,
                expiryService,
                approvalMapper,
                new ObjectMapper(),
                auditService,
                tenantContext);
        when(tenantContext.requireOrganizationId()).thenReturn(1L);

        requester = user(1L, "engineer@opspilot.dev", Role.ENGINEER);
        admin = user(2L, "admin@opspilot.dev", Role.ADMIN);

        com.opspilot.domain.Organization organization = new com.opspilot.domain.Organization();
        organization.setId(1L);
        organization.setName("Test Organization");

        MonitoredService service = new MonitoredService();
        service.setId(3L);
        service.setName("payment-service");
        service.setOrganization(organization);

        incident = new Incident();
        incident.setId(4L);
        incident.setOrganization(organization);
        incident.setReference("INC-1004");
        incident.setTitle("Payment failures");
        incident.setSeverity(IncidentSeverity.CRITICAL);
        incident.setStatus(IncidentStatus.OPEN);
        incident.setService(service);
        incident.setCreatedAt(Instant.now().minus(1, ChronoUnit.HOURS));

        investigation = new Investigation();
        investigation.setId(5L);
        investigation.setIncident(incident);
        investigation.setConfidence(78);
    }

    @Test
    void requesterCanNeverApproveTheirOwnRequest() {
        ApprovalRequest approval = pendingApproval(RiskLevel.MEDIUM, Instant.now().plus(1, ChronoUnit.HOURS));
        when(approvalRepository.findById(1L)).thenReturn(Optional.of(approval));

        SecurityUser actor = new SecurityUser(1L, requester.getEmail(), requester.getFullName(), Role.ENGINEER, true, 1L);

        assertThatThrownBy(() -> approvalService.approve(1L, null, actor, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("own request");

        verify(executionService, never()).executeApproved(any(), any(), any());
    }

    @Test
    void highRiskActionsRequireAnAdministrator() {
        ApprovalRequest approval = pendingApproval(RiskLevel.HIGH, Instant.now().plus(1, ChronoUnit.HOURS));
        when(approvalRepository.findById(2L)).thenReturn(Optional.of(approval));
        approval.setId(2L);

        SecurityUser engineerApprover = new SecurityUser(9L, "other@opspilot.dev", "Other Engineer", Role.ENGINEER, true, 1L);

        assertThatThrownBy(() -> approvalService.approve(2L, null, engineerApprover, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("administrator");

        verify(executionService, never()).executeApproved(any(), any(), any());
    }

    @Test
    void expiredApprovalsCannotBeApproved() {
        ApprovalRequest approval = pendingApproval(RiskLevel.MEDIUM, Instant.now().minus(1, ChronoUnit.HOURS));
        when(approvalRepository.findById(3L)).thenReturn(Optional.of(approval));
        approval.setId(3L);

        SecurityUser actor = new SecurityUser(2L, admin.getEmail(), admin.getFullName(), Role.ADMIN, true, 1L);

        assertThatThrownBy(() -> approvalService.approve(3L, null, actor, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void rejectedApprovalsCannotBeApprovedAgain() {
        ApprovalRequest approval = pendingApproval(RiskLevel.LOW, Instant.now().plus(1, ChronoUnit.HOURS));
        approval.setStatus(com.opspilot.domain.enums.ApprovalStatus.REJECTED);
        when(approvalRepository.findById(4L)).thenReturn(Optional.of(approval));
        approval.setId(4L);

        SecurityUser actor = new SecurityUser(2L, admin.getEmail(), admin.getFullName(), Role.ADMIN, true, 1L);

        assertThatThrownBy(() -> approvalService.approve(4L, null, actor, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("pending");
    }

    @Test
    void rejectionStoresTheReviewerAndReason() {
        ApprovalRequest approval = pendingApproval(RiskLevel.MEDIUM, Instant.now().plus(1, ChronoUnit.HOURS));
        approval.setId(6L);
        when(approvalRepository.findById(6L)).thenReturn(Optional.of(approval));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(approvalRepository.save(any(ApprovalRequest.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SecurityUser actor = new SecurityUser(2L, admin.getEmail(), admin.getFullName(), Role.ADMIN, true, 1L);
        approvalService.reject(6L, new ApprovalDtos.RejectRequest("Traffic drain is not justified"), actor, "127.0.0.1");

        assertThat(approval.getStatus()).isEqualTo(com.opspilot.domain.enums.ApprovalStatus.REJECTED);
        assertThat(approval.getReviewedBy()).isEqualTo(admin);
        assertThat(approval.getDecisionReason()).isEqualTo("Traffic drain is not justified");
    }

    private ApprovalRequest pendingApproval(RiskLevel riskLevel, Instant expiresAt) {
        ApprovalRequest approval = new ApprovalRequest();
        approval.setId(1L);
        approval.setInvestigation(investigation);
        approval.setIncident(incident);
        approval.setRequestedBy(requester);
        approval.setActionKey(ActionCatalog.SCALE_CONNECTION_POOL);
        approval.setActionLabel("Increase database connection pool size");
        approval.setRiskLevel(riskLevel);
        approval.setStatus(com.opspilot.domain.enums.ApprovalStatus.PENDING);
        approval.setRequestedAt(Instant.now().minus(1, ChronoUnit.HOURS));
        approval.setExpiresAt(expiresAt);
        return approval;
    }

    private User user(Long id, String email, Role role) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setFullName(role == Role.ADMIN ? "Avery Chen" : "Maya Rodriguez");
        user.setRole(role);
        user.setActive(true);
        return user;
    }
}
