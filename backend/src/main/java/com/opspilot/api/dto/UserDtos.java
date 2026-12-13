package com.opspilot.api.dto;

import com.opspilot.domain.User;
import com.opspilot.domain.enums.Role;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public final class UserDtos {

    private UserDtos() {
    }

    public record UserSummary(
            Long id,
            String email,
            String fullName,
            Role role,
            boolean active,
            Long organizationId,
            Instant lastLoginAt,
            Instant createdAt) {

        public static UserSummary from(User user) {
            return new UserSummary(
                    user.getId(),
                    user.getEmail(),
                    user.getFullName(),
                    user.getRole(),
                    user.isActive(),
                    user.getOrganizationId(),
                    user.getLastLoginAt(),
                    user.getCreatedAt());
        }
    }

    public record UpdateRoleRequest(@NotNull Role role) {
    }

    public record UpdateStatusRequest(@NotNull Boolean active) {
    }
}
