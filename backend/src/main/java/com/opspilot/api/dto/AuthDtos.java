package com.opspilot.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AuthDtos {

    public static final String PASSWORD_POLICY =
            "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{12,72}$";
    public static final String PASSWORD_POLICY_MESSAGE =
            "Password must be 12-72 characters and include upper case, lower case, a number and a symbol";

    private AuthDtos() {
    }

    /**
     * Registration is invitation-only. The token is issued by an organization
     * administrator and is bound to the invited email address.
     */
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Size(min = 12, max = 72)
            @Pattern(regexp = PASSWORD_POLICY, message = PASSWORD_POLICY_MESSAGE) String password,
            // Optional at the bean-validation layer: a missing token is refused by
            // the service with REGISTRATION_REQUIRES_INVITATION (403) rather than a
            // generic field error.
            @Size(max = 200) String invitationToken) {
    }

    /**
     * First-run setup only. Requires the deployment bootstrap token from the
     * environment and is refused once an organization or user already exists.
     */
    public record BootstrapRequest(
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Size(min = 12, max = 72)
            @Pattern(regexp = PASSWORD_POLICY, message = PASSWORD_POLICY_MESSAGE) String password,
            @NotBlank @Size(max = 160) String organizationName,
            @NotBlank @Size(max = 200) String bootstrapToken) {
    }

    public record RegistrationStatus(
            boolean bootstrapAvailable,
            boolean invitationRequired) {
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(max = 72) String password) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 12, max = 72)
            @Pattern(regexp = PASSWORD_POLICY, message = PASSWORD_POLICY_MESSAGE) String newPassword) {
    }

    public record AuthResponse(
            String accessToken,
            String tokenType,
            Instant expiresAt,
            UserDtos.UserSummary user) {
    }
}
