package com.opspilot.api;

import com.opspilot.api.dto.ApprovalDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.domain.enums.ApprovalStatus;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.ApprovalService;
import com.opspilot.util.PageRequests;
import com.opspilot.util.WebRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/approvals")
@Tag(name = "Approvals")
public class ApprovalController {

    private static final Set<String> SORTABLE = Set.of("requestedAt", "decidedAt", "status", "riskLevel");

    private final ApprovalService approvalService;
    private final CurrentUser currentUser;

    public ApprovalController(ApprovalService approvalService, CurrentUser currentUser) {
        this.approvalService = approvalService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public PageResponse<ApprovalDtos.ApprovalSummary> list(
            @RequestParam(required = false) ApprovalStatus status,
            @RequestParam(required = false) Long incidentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "requestedAt,desc") String sort) {
        return approvalService.list(
                status, incidentId,
                PageRequests.of(page, size, sort, SORTABLE, "requestedAt"));
    }

    @GetMapping("/{id}")
    public ApprovalDtos.ApprovalDetail get(@PathVariable Long id) {
        return approvalService.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ResponseEntity<ApprovalDtos.ApprovalSummary> create(
            @Valid @RequestBody ApprovalDtos.CreateApprovalRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(approvalService.create(request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ApprovalDtos.ApprovalDetail approve(
            @PathVariable Long id,
            @RequestBody(required = false) ApprovalDtos.ApproveRequest request,
            HttpServletRequest httpRequest) {
        return approvalService.approve(id, request, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ApprovalDtos.ApprovalDetail reject(
            @PathVariable Long id,
            @Valid @RequestBody ApprovalDtos.RejectRequest request,
            HttpServletRequest httpRequest) {
        return approvalService.reject(id, request, currentUser.require(), WebRequests.clientIp(httpRequest));
    }
}
