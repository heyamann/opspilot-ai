package com.opspilot.service;

import com.opspilot.api.dto.AuthDtos;
import com.opspilot.api.dto.UserDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationInvitation;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.OrganizationInvitationRepository;
import com.opspilot.repository.OrganizationRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.JwtService;
import com.opspilot.security.LoginAttemptService;
import com.opspilot.security.SecurityUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

@Service
public class AuthService {

    private static final int MINIMUM_BOOTSTRAP_TOKEN_LENGTH = 32;

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationInvitationRepository invitationRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;
    private final AuditService auditService;
    private final OrganizationService organizationService;
    private final InvitationTokenService invitationTokenService;
    private final String bootstrapToken;
    private final String dummyHash;

    public AuthService(
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            OrganizationInvitationRepository invitationRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            LoginAttemptService loginAttemptService,
            AuditService auditService,
            OrganizationService organizationService,
            InvitationTokenService invitationTokenService,
            @Value("${opspilot.bootstrap.token:}") String bootstrapToken) {
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.invitationRepository = invitationRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttemptService = loginAttemptService;
        this.auditService = auditService;
        this.organizationService = organizationService;
        this.invitationTokenService = invitationTokenService;
        this.bootstrapToken = bootstrapToken == null ? "" : bootstrapToken.trim();
        if (!this.bootstrapToken.isEmpty() && this.bootstrapToken.length() < MINIMUM_BOOTSTRAP_TOKEN_LENGTH) {
            throw new IllegalStateException("OPSPILOT_BOOTSTRAP_TOKEN must be at least "
                    + MINIMUM_BOOTSTRAP_TOKEN_LENGTH + " characters when set");
        }
        this.dummyHash = passwordEncoder.encode("opspilot-dummy-password-value");
    }

    /**
     * Invitation-only registration. The invitation fixes both the organization and
     * the role, so a new account can never grant itself administrator access.
     */
    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request, String ipAddress) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String rawToken = request.invitationToken() == null ? "" : request.invitationToken().trim();
        if (rawToken.isEmpty()) {
            throw ApiException.forbidden("REGISTRATION_REQUIRES_INVITATION",
                    "Registration is invitation-only. Ask an administrator of your organization for an invitation.");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }

        OrganizationInvitation invitation = invitationRepository
                .findByTokenHash(invitationTokenService.hash(rawToken))
                .orElseThrow(() -> ApiException.badRequest("INVITATION_INVALID",
                        "This invitation link is not valid"));
        if (invitation.getRevokedAt() != null) {
            throw ApiException.badRequest("INVITATION_REVOKED", "This invitation has been revoked");
        }
        if (invitation.getAcceptedAt() != null) {
            throw ApiException.conflict("INVITATION_ALREADY_USED", "This invitation has already been used");
        }
        if (invitation.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.badRequest("INVITATION_EXPIRED", "This invitation has expired");
        }
        if (!invitation.getEmail().equalsIgnoreCase(email)) {
            throw ApiException.forbidden("INVITATION_EMAIL_MISMATCH",
                    "This invitation was issued to a different email address");
        }

        Organization organization = invitation.getOrganization();
        User user = new User();
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(invitation.getRole());
        user.setActive(true);
        user.setLastLoginAt(Instant.now());
        user.setOrganization(organization);
        User saved = userRepository.save(user);
        organizationService.membership(organization, saved, invitation.getRole(), MembershipStatus.ACTIVE);

        invitation.setAcceptedAt(Instant.now());
        invitationRepository.save(invitation);

        auditService.recordForOrganization(organization.getId(), saved.getId(), saved.getEmail(),
                "USER_REGISTERED", "USER", String.valueOf(saved.getId()),
                AuditOutcome.SUCCESS, "Accepted an invitation to " + organization.getSlug()
                        + " with role " + invitation.getRole() + ".", ipAddress);
        auditService.recordForOrganization(organization.getId(), saved.getId(), saved.getEmail(),
                "INVITATION_ACCEPTED", "ORGANIZATION", String.valueOf(invitation.getId()),
                AuditOutcome.SUCCESS, invitation.getEmail() + " joined " + organization.getSlug(), ipAddress);

        return buildAuthResponse(saved);
    }

    /**
     * One-time first-run setup. Requires the deployment bootstrap token and is only
     * possible while the installation has no organizations and no users.
     */
    @Transactional
    public AuthDtos.AuthResponse bootstrap(AuthDtos.BootstrapRequest request, String ipAddress) {
        if (bootstrapToken.length() < MINIMUM_BOOTSTRAP_TOKEN_LENGTH) {
            throw ApiException.forbidden("BOOTSTRAP_DISABLED",
                    "Bootstrap is disabled. Set OPSPILOT_BOOTSTRAP_TOKEN on the server to enable first-run setup.");
        }
        if (!MessageDigest.isEqual(
                bootstrapToken.getBytes(StandardCharsets.UTF_8),
                request.bootstrapToken().trim().getBytes(StandardCharsets.UTF_8))) {
            throw ApiException.forbidden("BOOTSTRAP_TOKEN_INVALID", "The bootstrap token is not valid");
        }
        if (organizationRepository.count() > 0 || userRepository.count() > 0) {
            throw ApiException.conflict("BOOTSTRAP_ALREADY_COMPLETED",
                    "Initial setup has already been completed. Ask an administrator for an invitation.");
        }

        String email = request.email().trim().toLowerCase(Locale.ROOT);
        Organization organization = organizationService.createOrganization(
                request.organizationName(), "Initial organization created by the bootstrap administrator.");

        User user = new User();
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(Role.ADMIN);
        user.setActive(true);
        user.setLastLoginAt(Instant.now());
        user.setOrganization(organization);
        User saved = userRepository.save(user);
        organizationService.membership(organization, saved, Role.ADMIN, MembershipStatus.ACTIVE);

        // The organization and user are created in this transaction; the audit write
        // uses its own transaction and must run after they commit, otherwise its
        // organization foreign key would reference an uncommitted row.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                auditService.recordForOrganization(organization.getId(), saved.getId(), saved.getEmail(),
                        "BOOTSTRAP_ADMIN_CREATED", "ORGANIZATION", String.valueOf(organization.getId()),
                        AuditOutcome.SUCCESS, "First administrator created for " + organization.getSlug(), ipAddress);
            }
        });

        return buildAuthResponse(saved);
    }

    @Transactional(readOnly = true)
    public AuthDtos.RegistrationStatus registrationStatus() {
        boolean bootstrapAvailable = bootstrapToken.length() >= MINIMUM_BOOTSTRAP_TOKEN_LENGTH
                && organizationRepository.count() == 0
                && userRepository.count() == 0;
        return new AuthDtos.RegistrationStatus(bootstrapAvailable, true);
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request, String ipAddress) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String throttleKey = email + "|" + ipAddress;

        if (loginAttemptService.isLocked(throttleKey)) {
            long seconds = loginAttemptService.remainingLockSeconds(throttleKey);
            auditService.record(null, email, "LOGIN_BLOCKED", "AUTH", null, AuditOutcome.DENIED,
                    "Too many failed attempts. Locked for another " + seconds + " seconds.", ipAddress);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_LOCKED",
                    "Too many failed login attempts. Try again in " + Math.max(seconds, 1) + " seconds.");
        }

        User user = userRepository.findByEmailIgnoreCase(email)
                .filter(candidate -> candidate.getOrganization() != null)
                .orElse(null);
        boolean passwordMatches = passwordEncoder.matches(
                request.password(),
                user == null ? dummyHash : user.getPasswordHash());

        if (user == null || !passwordMatches) {
            loginAttemptService.recordFailure(throttleKey);
            auditService.record(user == null ? null : user.getId(), email, "LOGIN_FAILED", "AUTH", null,
                    AuditOutcome.FAILURE, "Invalid credentials", ipAddress);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Invalid email or password");
        }

        if (!user.isActive()) {
            auditService.record(user.getId(), email, "LOGIN_FAILED", "AUTH", String.valueOf(user.getId()),
                    AuditOutcome.DENIED, "Account is deactivated", ipAddress);
            throw ApiException.forbidden("ACCOUNT_DISABLED", "This account has been deactivated");
        }

        loginAttemptService.reset(throttleKey);
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        auditService.record(user.getId(), user.getEmail(), "LOGIN_SUCCEEDED", "AUTH", String.valueOf(user.getId()),
                AuditOutcome.SUCCESS, "Role " + user.getRole(), ipAddress);

        return buildAuthResponse(user);
    }

    @Transactional(readOnly = true)
    public UserDtos.UserSummary me(SecurityUser principal) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));
        return UserDtos.UserSummary.from(user);
    }

    @Transactional
    public void changePassword(SecurityUser principal, AuthDtos.ChangePasswordRequest request, String ipAddress) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            auditService.record(user.getId(), user.getEmail(), "PASSWORD_CHANGE_FAILED", "USER", String.valueOf(user.getId()),
                    AuditOutcome.FAILURE, "Current password did not match", ipAddress);
            throw ApiException.badRequest("INVALID_PASSWORD", "The current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("PASSWORD_REUSED", "The new password must differ from the current password");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        auditService.record(user.getId(), user.getEmail(), "PASSWORD_CHANGED", "USER", String.valueOf(user.getId()),
                AuditOutcome.SUCCESS, "Password rotated by the account owner", ipAddress);
    }

    private AuthDtos.AuthResponse buildAuthResponse(User user) {
        SecurityUser principal = SecurityUser.from(user);
        String token = jwtService.createToken(principal);
        Instant expiresAt = Instant.now().plus(jwtService.expirationMinutes(), ChronoUnit.MINUTES);
        return new AuthDtos.AuthResponse(token, "Bearer", expiresAt, UserDtos.UserSummary.from(user));
    }
}
