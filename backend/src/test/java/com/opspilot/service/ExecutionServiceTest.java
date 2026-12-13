package com.opspilot.service;

import com.opspilot.api.error.ApiException;
import com.opspilot.domain.ActionExecution;
import com.opspilot.domain.ApprovalRequest;
import com.opspilot.domain.Incident;
import com.opspilot.domain.Investigation;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.domain.enums.RiskLevel;
import com.opspilot.domain.enums.Role;
import com.opspilot.investigation.ActionCatalog;
import com.opspilot.repository.ActionExecutionRepository;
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
class ExecutionServiceTest {

    @Mock
    private ActionExecutionRepository executionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AuditService auditService;
    @Mock
    private com.opspilot.security.TenantContext tenantContext;

    private ExecutionService executionService;
    private ApprovalRequest approval;
    private SecurityUser actor;

    @BeforeEach
    void setUp() {
        executionService = new ExecutionService(
                executionRepository, userRepository, new ActionCatalog(), auditService, tenantContext);

        User reviewer = new User();
        reviewer.setId(2L);
        reviewer.setEmail("admin@opspilot.dev");
        reviewer.setFullName("Avery Chen");
        reviewer.setRole(Role.ADMIN);
        reviewer.setActive(true);

        com.opspilot.domain.Organization organization = new com.opspilot.domain.Organization();
        organization.setId(1L);

        Incident incident = new Incident();
        incident.setId(4L);
        incident.setOrganization(organization);
        incident.setReference("INC-1004");
        incident.setTitle("Payment failures");

        Investigation investigation = new Investigation();
        investigation.setId(5L);
        investigation.setIncident(incident);

        approval = new ApprovalRequest();
        approval.setId(7L);
        approval.setInvestigation(investigation);
        approval.setIncident(incident);
        approval.setReviewedBy(reviewer);
        approval.setRequestedBy(reviewer);
        approval.setActionKey(ActionCatalog.SCALE_CONNECTION_POOL);
        approval.setActionLabel("Increase database connection pool size");
        approval.setRiskLevel(RiskLevel.MEDIUM);
        approval.setStatus(ApprovalStatus.APPROVED);
        approval.setRequestedAt(Instant.now().minus(2, ChronoUnit.HOURS));
        approval.setExpiresAt(Instant.now().plus(2, ChronoUnit.HOURS));

        actor = new SecurityUser(2L, "admin@opspilot.dev", "Avery Chen", Role.ADMIN, true, 1L);
    }

    @Test
    void rejectedRequestsCannotExecute() {
        approval.setStatus(ApprovalStatus.REJECTED);

        assertThatThrownBy(() -> executionService.executeApproved(approval, actor, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Only approved requests");

        verify(executionRepository, never()).saveAndFlush(any());
    }

    @Test
    void duplicateExecutionsArePrevented() {
        when(executionRepository.existsByApprovalRequest_Id(7L)).thenReturn(true);

        assertThatThrownBy(() -> executionService.executeApproved(approval, actor, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("already produced an execution");

        verify(executionRepository, never()).saveAndFlush(any());
    }

    @Test
    void expiredApprovalsCannotExecute() {
        approval.setExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES));

        assertThatThrownBy(() -> executionService.executeApproved(approval, actor, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Expired approvals");

        verify(executionRepository, never()).saveAndFlush(any());
    }

    @Test
    void approvedAllowlistedActionExecutesAsASimulation() {
        User executor = new User();
        executor.setId(2L);
        executor.setEmail("admin@opspilot.dev");
        executor.setFullName("Avery Chen");
        executor.setRole(Role.ADMIN);

        when(executionRepository.existsByApprovalRequest_Id(7L)).thenReturn(false);
        when(userRepository.findById(2L)).thenReturn(Optional.of(executor));
        when(executionRepository.saveAndFlush(any(ActionExecution.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ActionExecution execution = executionService.executeApproved(approval, actor, "127.0.0.1");

        assertThat(execution.getStatus()).isEqualTo(com.opspilot.domain.enums.ExecutionStatus.SUCCEEDED);
        assertThat(execution.getOutcome()).contains("controlled simulation");
        assertThat(execution.getActionKey()).isEqualTo(ActionCatalog.SCALE_CONNECTION_POOL);
        verify(auditService).record(any(), any(), any(), any(), any(), any(), any(), any());
    }
}
