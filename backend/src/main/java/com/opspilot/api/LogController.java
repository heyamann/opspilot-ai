package com.opspilot.api;

import com.opspilot.api.dto.LogDtos;
import com.opspilot.api.dto.PageResponse;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.service.LogService;
import com.opspilot.util.PageRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/logs")
@Tag(name = "Logs")
public class LogController {

    private static final Set<String> SORTABLE =
            Set.of("occurredAt", "severity", "httpStatus", "latencyMs", "id");

    private final LogService logService;

    public LogController(LogService logService) {
        this.logService = logService;
    }

    @GetMapping
    public PageResponse<LogDtos.LogEntry> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long serviceId,
            @RequestParam(required = false) Long incidentId,
            @RequestParam(required = false) LogSeverity severity,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false) String logger,
            @RequestParam(required = false) String environment,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "occurredAt,desc") String sort) {
        return logService.search(
                q, serviceId, incidentId, severity, traceId, logger, environment, from, to,
                PageRequests.of(page, size, sort, SORTABLE, "occurredAt"));
    }

    @GetMapping("/search")
    public PageResponse<LogDtos.LogEntry> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long serviceId,
            @RequestParam(required = false) Long incidentId,
            @RequestParam(required = false) LogSeverity severity,
            @RequestParam(required = false) String traceId,
            @RequestParam(required = false) String logger,
            @RequestParam(required = false) String environment,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "occurredAt,desc") String sort) {
        return logService.search(
                q, serviceId, incidentId, severity, traceId, logger, environment, from, to,
                PageRequests.of(page, size, sort, SORTABLE, "occurredAt"));
    }
}
