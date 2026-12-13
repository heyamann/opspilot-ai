package com.opspilot.api.dto;

import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationInvitation;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class OrganizationDtos {

    private OrganizationDtos() {
    }

    public record OrganizationView(
            Long id,
            String name,
            String slug,
            String description,
            boolean archived,
            long memberCount,
            long serviceCount,
            Instant createdAt,
            Instant updatedAt) {

        public static OrganizationView from(Organization organization, long memberCount, long serviceCount) {
            return new OrganizationView(
                    organization.getId(),
                    organization.getName(),
                    organization.getSlug(),
                    organization.getDescription(),
                    organization.isArchived(),
                    memberCount,
                    serviceCount,
                    organization.getCreatedAt(),
                    organization.getUpdatedAt());
        }
    }

    public record CreateOrganizationRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 1000) String description) {
    }

    public record UpdateOrganizationRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 1000) String description) {
    }

    public record MemberView(
            Long membershipId,
            Long userId,
            String email,
            String fullName,
            Role role,
            MembershipStatus status,
            Instant joinedAt,
            Instant lastLoginAt) {

        public static MemberView from(OrganizationMember member) {
            return new MemberView(
                    member.getId(),
                    member.getUser().getId(),
                    member.getUser().getEmail(),
                    member.getUser().getFullName(),
                    member.getRole(),
                    member.getStatus(),
                    member.getCreatedAt(),
                    member.getUser().getLastLoginAt());
        }
    }

    public record CreateInvitationRequest(
            @NotBlank @Email @Size(max = 190) String email,
            @NotNull Role role) {
    }

    /** Returned once: the raw token is never persisted or returned again. */
    public record InvitationCreated(
            Long id,
            String email,
            Role role,
            String token,
            Instant expiresAt,
            String registerPath) {
    }

    public record InvitationView(
            Long id,
            String email,
            Role role,
            String invitedBy,
            Instant createdAt,
            Instant expiresAt,
            boolean accepted,
            boolean revoked,
            boolean expired) {

        public static InvitationView from(OrganizationInvitation invitation) {
            Instant now = Instant.now();
            return new InvitationView(
                    invitation.getId(),
                    invitation.getEmail(),
                    invitation.getRole(),
                    invitation.getInvitedBy().getFullName(),
                    invitation.getCreatedAt(),
                    invitation.getExpiresAt(),
                    invitation.getAcceptedAt() != null,
                    invitation.getRevokedAt() != null,
                    invitation.getAcceptedAt() == null
                            && invitation.getRevokedAt() == null
                            && invitation.getExpiresAt().isBefore(now));
        }
    }

    public record AddMemberRequest(
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Size(min = 12, max = 72)
            @Pattern(regexp = AuthDtos.PASSWORD_POLICY, message = AuthDtos.PASSWORD_POLICY_MESSAGE) String temporaryPassword,
            @NotNull Role role) {
    }

    public record UpdateMemberRoleRequest(@NotNull Role role) {
    }

    public record UpdateMemberStatusRequest(@NotNull Boolean active) {
    }
}
