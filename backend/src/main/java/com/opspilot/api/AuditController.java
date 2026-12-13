package com.opspilot.api;

import com.opspilot.api.dto.AuditDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.service.AuditService;
import com.opspilot.util.PageRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/audit-logs")
@Tag(name = "Audit")
public class AuditController {

    private static final Set<String> SORTABLE = Set.of("createdAt", "action", "actorEmail", "outcome");

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<AuditDtos.AuditEntry> list(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) AuditOutcome outcome,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        var pageable = PageRequests.of(page, size, sort, SORTABLE, "createdAt");
        var result = auditService.search(action, actorEmail, entityType, outcome, from, to, pageable);
        return PageResponse.from(result, AuditDtos.AuditEntry::from);
    }
}
