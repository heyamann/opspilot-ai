package com.opspilot.api;

import com.opspilot.api.dto.IncidentDtos;
import com.opspilot.api.dto.InvestigationDtos;
import com.opspilot.api.dto.LogDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.domain.enums.IncidentSeverity;
import com.opspilot.domain.enums.IncidentStatus;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.IncidentService;
import com.opspilot.service.InvestigationService;
import com.opspilot.service.LogService;
import com.opspilot.util.PageRequests;
import com.opspilot.util.WebRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/incidents")
@Tag(name = "Incidents")
public class IncidentController {

    private static final Set<String> SORTABLE =
            Set.of("createdAt", "updatedAt", "severity", "status", "reference", "title");

    private final IncidentService incidentService;
    private final InvestigationService investigationService;
    private final LogService logService;
    private final CurrentUser currentUser;

    public IncidentController(
            IncidentService incidentService,
            InvestigationService investigationService,
            LogService logService,
            CurrentUser currentUser) {
        this.incidentService = incidentService;
        this.investigationService = investigationService;
        this.logService = logService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public PageResponse<IncidentDtos.IncidentSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) IncidentSeverity severity,
            @RequestParam(required = false) Long serviceId,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return incidentService.list(
                q, status, severity, serviceId, assigneeId,
                PageRequests.of(page, size, sort, SORTABLE, "createdAt"));
    }

    @GetMapping("/{id}")
    public IncidentDtos.IncidentDetail get(@PathVariable Long id) {
        return incidentService.get(id);
    }

    @GetMapping("/{id}/logs")
    public List<LogDtos.LogEntry> logs(@PathVariable Long id) {
        incidentService.requireIncident(id);
        return logService.forIncident(id);
    }

    @GetMapping("/{id}/evidence")
    public List<InvestigationDtos.IncidentEvidenceView> evidence(@PathVariable Long id) {
        return investigationService.evidenceForIncident(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ResponseEntity<IncidentDtos.IncidentDetail> create(
            @Valid @RequestBody IncidentDtos.CreateIncidentRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(incidentService.create(request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public IncidentDtos.IncidentDetail update(
            @PathVariable Long id,
            @Valid @RequestBody IncidentDtos.UpdateIncidentRequest request,
            HttpServletRequest httpRequest) {
        return incidentService.update(id, request, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public IncidentDtos.IncidentDetail updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody IncidentDtos.UpdateStatusRequest request,
            HttpServletRequest httpRequest) {
        return incidentService.changeStatus(id, request, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PatchMapping("/{id}/assign")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public IncidentDtos.IncidentDetail assign(
            @PathVariable Long id,
            @RequestBody IncidentDtos.AssignRequest request,
            HttpServletRequest httpRequest) {
        return incidentService.assign(id, request.assigneeId(), currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping("/{id}/investigate")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public InvestigationDtos.InvestigationDetail investigate(
            @PathVariable Long id,
            HttpServletRequest httpRequest) {
        return investigationService.investigate(id, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping("/{id}/comments")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER','VIEWER')")
    public ResponseEntity<IncidentDtos.CommentView> comment(
            @PathVariable Long id,
            @Valid @RequestBody IncidentDtos.AddCommentRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                incidentService.addComment(id, request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @PostMapping("/{id}/reopen")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public IncidentDtos.IncidentDetail reopen(
            @PathVariable Long id,
            @RequestBody(required = false) IncidentDtos.ReopenRequest request,
            HttpServletRequest httpRequest) {
        return incidentService.reopen(id, request, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping("/{id}/attach-logs")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public List<LogDtos.LogEntry> attachLogs(@PathVariable Long id, HttpServletRequest httpRequest) {
        incidentService.attachSupportingLogs(id, currentUser.require(), WebRequests.clientIp(httpRequest));
        return logService.forIncident(id);
    }
}
