package com.opspilot.api;

import com.opspilot.api.dto.OrganizationDtos;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.OrganizationService;
import com.opspilot.util.WebRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/organizations")
@Tag(name = "Organizations")
public class OrganizationController {

    private final OrganizationService organizationService;
    private final CurrentUser currentUser;

    public OrganizationController(OrganizationService organizationService, CurrentUser currentUser) {
        this.organizationService = organizationService;
        this.currentUser = currentUser;
    }

    @GetMapping("/current")
    public OrganizationDtos.OrganizationView current() {
        return organizationService.current();
    }

    @GetMapping
    public List<OrganizationDtos.OrganizationView> mine() {
        return organizationService.mine(currentUser.require());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OrganizationDtos.OrganizationView> create(
            @Valid @RequestBody OrganizationDtos.CreateOrganizationRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED).body(organizationService.create(
                request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @PutMapping("/current")
    @PreAuthorize("hasRole('ADMIN')")
    public OrganizationDtos.OrganizationView update(
            @Valid @RequestBody OrganizationDtos.UpdateOrganizationRequest request,
            HttpServletRequest httpRequest) {
        return organizationService.update(request, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @GetMapping("/members")
    public List<OrganizationDtos.MemberView> members() {
        return organizationService.members();
    }

    @GetMapping("/members/engineers")
    public List<OrganizationDtos.MemberView> engineers() {
        return organizationService.assignableEngineers();
    }

    @GetMapping("/invitations")
    @PreAuthorize("hasRole('ADMIN')")
    public List<OrganizationDtos.InvitationView> invitations() {
        return organizationService.invitations();
    }

    @PostMapping("/invitations")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OrganizationDtos.InvitationCreated> invite(
            @Valid @RequestBody OrganizationDtos.CreateInvitationRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED).body(organizationService.createInvitation(
                request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @DeleteMapping("/invitations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public OrganizationDtos.InvitationView revokeInvitation(
            @PathVariable Long id, HttpServletRequest httpRequest) {
        return organizationService.revokeInvitation(
                id, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping("/members")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<OrganizationDtos.MemberView> addMember(
            @Valid @RequestBody OrganizationDtos.AddMemberRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED).body(organizationService.addMember(
                request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @PatchMapping("/members/{userId}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public OrganizationDtos.MemberView updateRole(
            @PathVariable Long userId,
            @Valid @RequestBody OrganizationDtos.UpdateMemberRoleRequest request,
            HttpServletRequest httpRequest) {
        return organizationService.updateRole(
                userId, request.role(), currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PatchMapping("/members/{userId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public OrganizationDtos.MemberView updateStatus(
            @PathVariable Long userId,
            @Valid @RequestBody OrganizationDtos.UpdateMemberStatusRequest request,
            HttpServletRequest httpRequest) {
        return organizationService.updateStatus(
                userId, request.active(), currentUser.require(), WebRequests.clientIp(httpRequest));
    }
}
