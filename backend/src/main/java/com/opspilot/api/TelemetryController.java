package com.opspilot.api;

import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.dto.TelemetryDtos;
import com.opspilot.domain.enums.LogSeverity;
import com.opspilot.ingestion.TelemetryIngestionService;
import com.opspilot.repository.MetricSampleRepository;
import com.opspilot.repository.TelemetryEventRepository;
import com.opspilot.security.TenantContext;
import com.opspilot.util.PageRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/telemetry")
@Tag(name = "Telemetry")
public class TelemetryController {

    private static final Set<String> SORTABLE = Set.of("occurredAt", "severity", "name", "id");

    private final TelemetryIngestionService ingestionService;
    private final TelemetryEventRepository eventRepository;
    private final MetricSampleRepository metricRepository;
    private final TenantContext tenantContext;

    public TelemetryController(
            TelemetryIngestionService ingestionService,
            TelemetryEventRepository eventRepository,
            MetricSampleRepository metricRepository,
            TenantContext tenantContext) {
        this.ingestionService = ingestionService;
        this.eventRepository = eventRepository;
        this.metricRepository = metricRepository;
        this.tenantContext = tenantContext;
    }

    @GetMapping("/events")
    public PageResponse<TelemetryDtos.TelemetryEventView> events(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long serviceId,
            @RequestParam(required = false) LogSeverity severity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "occurredAt,desc") String sort) {
        return ingestionService.searchEvents(
                tenantContext.requireOrganizationId(),
                q, serviceId, severity, from, to,
                PageRequests.of(page, size, sort, SORTABLE, "occurredAt"));
    }

    @GetMapping("/recent")
    public TelemetryDtos.RecentTelemetry recent() {
        Long organizationId = tenantContext.requireOrganizationId();
        List<TelemetryDtos.MetricSampleView> metrics = metricRepository
                .findTop12ByOrganization_IdOrderByOccurredAtDesc(organizationId).stream()
                .map(TelemetryDtos.MetricSampleView::from)
                .toList();
        List<TelemetryDtos.TelemetryEventView> events = eventRepository
                .findTop10ByOrganization_IdOrderByOccurredAtDesc(organizationId).stream()
                .map(TelemetryDtos.TelemetryEventView::from)
                .toList();
        return new TelemetryDtos.RecentTelemetry(events, metrics);
    }
}
