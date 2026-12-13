package com.opspilot.api;

import com.opspilot.api.dto.TelemetryDtos;
import com.opspilot.ingestion.IngestionAuthenticationFilter;
import com.opspilot.ingestion.TelemetryIngestionService;
import com.opspilot.service.ServiceCredentialService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Machine-to-machine ingestion API. Authentication is a per-service credential,
 * never a user JWT; the credential also fixes the organization, so a payload can
 * never write into another tenant.
 */
@RestController
@RequestMapping("/api/ingestion/v1")
@Tag(name = "Telemetry ingestion")
public class IngestionController {

    private final TelemetryIngestionService ingestionService;

    public IngestionController(TelemetryIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/logs")
    public ResponseEntity<TelemetryDtos.IngestionResponse> logs(
            @Valid @RequestBody TelemetryDtos.LogBatch batch, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
                ingestionService.ingestLogs(authenticated(request), batch));
    }

    @PostMapping("/events")
    public ResponseEntity<TelemetryDtos.IngestionResponse> events(
            @Valid @RequestBody TelemetryDtos.EventBatch batch, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
                ingestionService.ingestEvents(authenticated(request), batch));
    }

    @PostMapping("/metrics")
    public ResponseEntity<TelemetryDtos.IngestionResponse> metrics(
            @Valid @RequestBody TelemetryDtos.MetricBatch batch, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(
                ingestionService.ingestMetrics(authenticated(request), batch));
    }

    private ServiceCredentialService.AuthenticatedService authenticated(HttpServletRequest request) {
        Object attribute = request.getAttribute(IngestionAuthenticationFilter.AUTHENTICATED_ATTRIBUTE);
        if (attribute instanceof ServiceCredentialService.AuthenticatedService service) {
            return service;
        }
        // The filter always runs first; this is a defensive guard only.
        throw com.opspilot.api.error.ApiException.unauthorized(
                "INVALID_INGESTION_CREDENTIAL", "A valid service ingestion credential is required");
    }
}
