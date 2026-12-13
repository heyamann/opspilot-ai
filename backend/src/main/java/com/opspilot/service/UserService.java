package com.opspilot.service;

import com.opspilot.api.dto.OrganizationDtos;
import com.opspilot.api.dto.UserDtos;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.security.SecurityUser;
import com.opspilot.security.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserService {

    private final OrganizationService organizationService;
    private final TenantContext tenantContext;

    public UserService(OrganizationService organizationService, TenantContext tenantContext) {
        this.organizationService = organizationService;
        this.tenantContext = tenantContext;
    }

    @Transactional(readOnly = true)
    public List<UserDtos.UserSummary> listAll() {
        return organizationService.members().stream().map(this::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public List<UserDtos.UserSummary> assignableEngineers() {
        return organizationService.assignableEngineers().stream().map(this::toSummary).toList();
    }

    @Transactional
    public UserDtos.UserSummary updateRole(SecurityUser actor, Long userId, Role role, String ipAddress) {
        return toSummary(organizationService.updateRole(userId, role, actor, ipAddress));
    }

    @Transactional
    public UserDtos.UserSummary updateStatus(SecurityUser actor, Long userId, boolean active, String ipAddress) {
        return toSummary(organizationService.updateStatus(userId, active, actor, ipAddress));
    }

    private UserDtos.UserSummary toSummary(OrganizationDtos.MemberView member) {
        return new UserDtos.UserSummary(
                member.userId(),
                member.email(),
                member.fullName(),
                member.role(),
                member.status() == MembershipStatus.ACTIVE,
                tenantContext.optionalOrganizationId(),
                member.lastLoginAt(),
                member.joinedAt());
    }
}
