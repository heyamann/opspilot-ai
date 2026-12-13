package com.opspilot.api;

import com.opspilot.api.dto.ExecutionDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.service.ExecutionService;
import com.opspilot.util.PageRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/executions")
@Tag(name = "Executions")
public class ExecutionController {

    private static final Set<String> SORTABLE = Set.of("startedAt", "completedAt", "status");

    private final ExecutionService executionService;

    public ExecutionController(ExecutionService executionService) {
        this.executionService = executionService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public PageResponse<ExecutionDtos.ExecutionSummary> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "startedAt,desc") String sort) {
        return executionService.list(PageRequests.of(page, size, sort, SORTABLE, "startedAt"));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ExecutionDtos.ExecutionSummary get(@PathVariable Long id) {
        return executionService.get(id);
    }
}
