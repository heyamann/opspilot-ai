package com.opspilot.service;

import com.opspilot.api.dto.OrganizationDtos;
import com.opspilot.api.error.ApiException;
import com.opspilot.domain.Organization;
import com.opspilot.domain.OrganizationInvitation;
import com.opspilot.domain.OrganizationMember;
import com.opspilot.domain.User;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.domain.enums.MembershipStatus;
import com.opspilot.domain.enums.Role;
import com.opspilot.repository.OrganizationInvitationRepository;
import com.opspilot.repository.OrganizationMemberRepository;
import com.opspilot.repository.OrganizationRepository;
import com.opspilot.repository.ServiceRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.SecurityUser;
import com.opspilot.security.TenantContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

@Service
public class OrganizationService {

    private static final long INVITATION_WINDOW_HOURS = 72;

    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository memberRepository;
    private final OrganizationInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final ServiceRepository serviceRepository;
    private final PasswordEncoder passwordEncoder;
    private final InvitationTokenService invitationTokenService;
    private final AuditService auditService;
    private final TenantContext tenantContext;

    public OrganizationService(
            OrganizationRepository organizationRepository,
            OrganizationMemberRepository memberRepository,
            OrganizationInvitationRepository invitationRepository,
            UserRepository userRepository,
            ServiceRepository serviceRepository,
            PasswordEncoder passwordEncoder,
            InvitationTokenService invitationTokenService,
            AuditService auditService,
            TenantContext tenantContext) {
        this.organizationRepository = organizationRepository;
        this.memberRepository = memberRepository;
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.serviceRepository = serviceRepository;
        this.passwordEncoder = passwordEncoder;
        this.invitationTokenService = invitationTokenService;
        this.auditService = auditService;
        this.tenantContext = tenantContext;
    }

    @Transactional(readOnly = true)
    public OrganizationDtos.OrganizationView current() {
        Long organizationId = tenantContext.requireOrganizationId();
        Organization organization = requireOrganization(organizationId);
        return view(organization);
    }

    @Transactional(readOnly = true)
    public List<OrganizationDtos.OrganizationView> mine(SecurityUser actor) {
        return memberRepository.findByOrganization_IdOrderByUser_FullNameAsc(actor.organizationId() == null ? -1L : actor.organizationId())
                .stream()
                .map(OrganizationMember::getOrganization)
                .distinct()
                .map(this::view)
                .toList();
    }

    @Transactional
    public OrganizationDtos.OrganizationView update(
            OrganizationDtos.UpdateOrganizationRequest request, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        Organization organization = requireOrganization(organizationId);
        String previousName = organization.getName();
        organization.setName(request.name().trim());
        organization.setDescription(request.description() == null ? null : request.description().trim());
        organizationRepository.save(organization);
        auditService.record(actor.id(), actor.email(), "ORGANIZATION_UPDATED", "ORGANIZATION",
                String.valueOf(organizationId), AuditOutcome.SUCCESS,
                previousName + " -> " + organization.getName(), ipAddress);
        return view(organization);
    }

    /**
     * Creates an organization with the caller as its first administrator and makes it
     * the caller's active organization. Existing data stays in the previous tenant.
     */
    @Transactional
    public OrganizationDtos.OrganizationView create(
            OrganizationDtos.CreateOrganizationRequest request, SecurityUser actor, String ipAddress) {
        Organization organization = createOrganization(request.name(), request.description());
        User user = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));
        membership(organization, user, Role.ADMIN, MembershipStatus.ACTIVE);
        user.setOrganization(organization);
        user.setRole(Role.ADMIN);
        userRepository.save(user);

        auditService.record(actor.id(), actor.email(), "ORGANIZATION_CREATED", "ORGANIZATION",
                String.valueOf(organization.getId()), AuditOutcome.SUCCESS,
                organization.getName() + " (" + organization.getSlug() + ")", ipAddress);
        return view(organization);
    }

    @Transactional(readOnly = true)
    public List<OrganizationDtos.MemberView> members() {
        Long organizationId = tenantContext.requireOrganizationId();
        return memberRepository.findByOrganization_IdOrderByUser_FullNameAsc(organizationId).stream()
                .map(OrganizationDtos.MemberView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<OrganizationDtos.MemberView> assignableEngineers() {
        Long organizationId = tenantContext.requireOrganizationId();
        return memberRepository.findByOrganization_IdOrderByUser_FullNameAsc(organizationId).stream()
                .filter(member -> member.getStatus() == MembershipStatus.ACTIVE)
                .filter(member -> member.getRole() == Role.ENGINEER || member.getRole() == Role.ADMIN)
                .map(OrganizationDtos.MemberView::from)
                .toList();
    }

    @Transactional
    public OrganizationDtos.MemberView addMember(
            OrganizationDtos.AddMemberRequest request, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        Organization organization = requireOrganization(organizationId);
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_ALREADY_REGISTERED",
                    "A user with this email already exists. Accounts are global across organizations.");
        }

        User user = new User();
        user.setEmail(email);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.temporaryPassword()));
        user.setRole(request.role());
        user.setActive(true);
        user.setOrganization(organization);
        User saved = userRepository.save(user);

        OrganizationMember membership = membership(organization, saved, request.role(), MembershipStatus.ACTIVE);
        auditService.record(actor.id(), actor.email(), "MEMBER_ADDED", "ORGANIZATION",
                String.valueOf(organizationId), AuditOutcome.SUCCESS,
                saved.getEmail() + " as " + request.role(), ipAddress);
        return OrganizationDtos.MemberView.from(membership);
    }

    @Transactional
    public OrganizationDtos.MemberView updateRole(
            Long userId, Role role, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        OrganizationMember membership = requireMembership(organizationId, userId, actor);

        if (membership.getUser().getId().equals(actor.id())) {
            throw ApiException.badRequest("SELF_ROLE_CHANGE", "You cannot change your own role");
        }
        if (membership.getRole() == Role.ADMIN && role != Role.ADMIN) {
            guardLastAdmin(organizationId);
        }

        Role previous = membership.getRole();
        membership.setRole(role);
        memberRepository.save(membership);

        User user = membership.getUser();
        user.setRole(role);
        userRepository.save(user);

        auditService.record(actor.id(), actor.email(), "MEMBER_ROLE_CHANGED", "USER",
                String.valueOf(userId), AuditOutcome.SUCCESS,
                previous + " -> " + role + " for " + user.getEmail(), ipAddress);
        return OrganizationDtos.MemberView.from(membership);
    }

    @Transactional
    public OrganizationDtos.MemberView updateStatus(
            Long userId, boolean active, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        OrganizationMember membership = requireMembership(organizationId, userId, actor);

        if (membership.getUser().getId().equals(actor.id()) && !active) {
            throw ApiException.badRequest("SELF_DEACTIVATION", "You cannot deactivate your own account");
        }
        if (!active && membership.getRole() == Role.ADMIN) {
            guardLastAdmin(organizationId);
        }

        membership.setStatus(active ? MembershipStatus.ACTIVE : MembershipStatus.DEACTIVATED);
        memberRepository.save(membership);

        User user = membership.getUser();
        user.setActive(active);
        userRepository.save(user);

        auditService.record(actor.id(), actor.email(), active ? "MEMBER_ACTIVATED" : "MEMBER_DEACTIVATED",
                "USER", String.valueOf(userId), AuditOutcome.SUCCESS, user.getEmail(), ipAddress);
        return OrganizationDtos.MemberView.from(membership);
    }

    /**
     * Issues a single-use invitation for an existing tenant. Any authenticated
     * account in the tenant can be invited by an administrator; the invited role is
     * fixed in the invitation and cannot be raised by the invitee.
     */
    @Transactional
    public OrganizationDtos.InvitationCreated createInvitation(
            OrganizationDtos.CreateInvitationRequest request, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        Organization organization = requireOrganization(organizationId);
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_ALREADY_REGISTERED",
                    "A user with this email already exists. Accounts are global across organizations.");
        }
        if (invitationRepository.existsByOrganization_IdAndEmailIgnoreCaseAndAcceptedAtIsNullAndRevokedAtIsNull(
                organizationId, email)) {
            throw ApiException.conflict("INVITATION_ALREADY_PENDING",
                    "An active invitation for this email already exists");
        }

        User inviter = userRepository.findById(actor.id())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User no longer exists"));

        String token = invitationTokenService.generateToken();
        OrganizationInvitation invitation = new OrganizationInvitation();
        invitation.setOrganization(organization);
        invitation.setEmail(email);
        invitation.setRole(request.role());
        invitation.setTokenHash(invitationTokenService.hash(token));
        invitation.setInvitedBy(inviter);
        invitation.setExpiresAt(Instant.now().plus(INVITATION_WINDOW_HOURS, ChronoUnit.HOURS));
        OrganizationInvitation saved = invitationRepository.save(invitation);

        auditService.record(actor.id(), actor.email(), "INVITATION_CREATED", "ORGANIZATION",
                String.valueOf(saved.getId()), AuditOutcome.SUCCESS,
                saved.getEmail() + " as " + saved.getRole() + " in " + organization.getSlug(), ipAddress);

        return new OrganizationDtos.InvitationCreated(
                saved.getId(),
                saved.getEmail(),
                saved.getRole(),
                token,
                saved.getExpiresAt(),
                "/register?invite=" + token);
    }

    @Transactional(readOnly = true)
    public List<OrganizationDtos.InvitationView> invitations() {
        Long organizationId = tenantContext.requireOrganizationId();
        return invitationRepository.findByOrganization_IdOrderByCreatedAtDesc(organizationId).stream()
                .limit(20)
                .map(OrganizationDtos.InvitationView::from)
                .toList();
    }

    @Transactional
    public OrganizationDtos.InvitationView revokeInvitation(Long invitationId, SecurityUser actor, String ipAddress) {
        Long organizationId = tenantContext.requireOrganizationId();
        OrganizationInvitation invitation = invitationRepository
                .findByIdAndOrganization_Id(invitationId, organizationId)
                .orElseThrow(() -> ApiException.notFound("INVITATION_NOT_FOUND",
                        "Invitation " + invitationId + " was not found"));
        if (invitation.getAcceptedAt() != null) {
            throw ApiException.conflict("INVITATION_ALREADY_ACCEPTED",
                    "An accepted invitation can no longer be revoked");
        }
        if (invitation.getRevokedAt() == null) {
            invitation.setRevokedAt(Instant.now());
            invitationRepository.save(invitation);
            auditService.record(actor.id(), actor.email(), "INVITATION_REVOKED", "ORGANIZATION",
                    String.valueOf(invitationId), AuditOutcome.SUCCESS,
                    invitation.getEmail() + " invitation revoked", ipAddress);
        }
        return OrganizationDtos.InvitationView.from(invitation);
    }

    /** Used by the one-time bootstrap flow: a brand new tenant for a brand new admin. */
    @Transactional
    public Organization createOrganization(String name, String description) {
        Organization organization = new Organization();
        organization.setName(name.trim());
        organization.setSlug(uniqueSlug(name));
        organization.setDescription(description == null ? null : description.trim());
        organization.setArchived(false);
        return organizationRepository.save(organization);
    }

    @Transactional
    public OrganizationMember membership(
            Organization organization, User user, Role role, MembershipStatus status) {
        OrganizationMember member = new OrganizationMember();
        member.setOrganization(organization);
        member.setUser(user);
        member.setRole(role);
        member.setStatus(status);
        return memberRepository.save(member);
    }

    @Transactional(readOnly = true)
    public Organization requireOrganization(Long organizationId) {
        return organizationRepository.findById(organizationId)
                .orElseThrow(() -> ApiException.notFound("ORGANIZATION_NOT_FOUND",
                        "Organization " + organizationId + " was not found"));
    }

    private OrganizationMember requireMembership(Long organizationId, Long userId, SecurityUser actor) {
        return memberRepository.findByOrganization_IdAndUser_Id(organizationId, userId)
                .orElseThrow(() -> ApiException.notFound("MEMBER_NOT_FOUND",
                        "User " + userId + " is not a member of your organization"));
    }

    private void guardLastAdmin(Long organizationId) {
        long admins = memberRepository.countByOrganization_IdAndRoleAndStatus(
                organizationId, Role.ADMIN, MembershipStatus.ACTIVE);
        if (admins <= 1) {
            throw ApiException.conflict("LAST_ADMIN", "At least one active administrator must remain");
        }
    }

    private OrganizationDtos.OrganizationView view(Organization organization) {
        long members = memberRepository.findByOrganization_IdOrderByUser_FullNameAsc(organization.getId()).size();
        long services = serviceRepository.countByOrganization_IdAndArchivedFalse(organization.getId());
        return OrganizationDtos.OrganizationView.from(organization, members, services);
    }

    private String uniqueSlug(String name) {
        String base = name.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        if (base.isBlank()) {
            base = "workspace";
        }
        if (base.length() > 64) {
            base = base.substring(0, 64);
        }
        String slug = base;
        int suffix = 1;
        while (organizationRepository.existsBySlugIgnoreCase(slug)) {
            slug = base + "-" + (++suffix);
        }
        return slug;
    }

    public Instant now() {
        return Instant.now();
    }
}
