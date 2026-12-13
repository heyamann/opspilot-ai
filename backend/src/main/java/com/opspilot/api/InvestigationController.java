package com.opspilot.api;

import com.opspilot.api.dto.InvestigationDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.service.InvestigationService;
import com.opspilot.util.PageRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/investigations")
@Tag(name = "Investigations")
public class InvestigationController {

    private static final Set<String> SORTABLE = Set.of("createdAt", "confidence", "status", "durationMs");

    private final InvestigationService investigationService;

    public InvestigationController(InvestigationService investigationService) {
        this.investigationService = investigationService;
    }

    @GetMapping
    public PageResponse<InvestigationDtos.InvestigationSummary> list(
            @RequestParam(required = false) Long incidentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return investigationService.list(
                incidentId,
                PageRequests.of(page, size, sort, SORTABLE, "createdAt"));
    }

    @GetMapping("/{id}")
    public InvestigationDtos.InvestigationDetail get(@PathVariable Long id) {
        return investigationService.get(id);
    }
}
