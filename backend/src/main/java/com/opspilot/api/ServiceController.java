package com.opspilot.api;

import com.opspilot.api.dto.PageResponse;
import com.opspilot.api.dto.ServiceDtos;
import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.ServiceEnvironment;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.ServiceCatalogService;
import com.opspilot.util.PageRequests;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/services")
@Tag(name = "Services")
public class ServiceController {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt", "name", "healthStatus", "environment");

    private final ServiceCatalogService serviceCatalogService;
    private final CurrentUser currentUser;

    public ServiceController(ServiceCatalogService serviceCatalogService, CurrentUser currentUser) {
        this.serviceCatalogService = serviceCatalogService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public PageResponse<ServiceDtos.ServiceSummary> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ServiceEnvironment environment,
            @RequestParam(required = false) HealthStatus healthStatus,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name,asc") String sort) {
        return serviceCatalogService.list(
                q, environment, healthStatus, includeArchived,
                PageRequests.of(page, size, sort, SORTABLE, "name"));
    }

    @GetMapping("/{id}")
    public ServiceDtos.ServiceDetail get(@PathVariable Long id) {
        return serviceCatalogService.get(id);
    }

    @GetMapping("/{id}/dependencies")
    public List<ServiceDtos.DependencyView> dependencies(@PathVariable Long id) {
        return serviceCatalogService.dependencies(id);
    }

    @GetMapping("/{id}/integration")
    public ServiceDtos.IntegrationView integration(@PathVariable Long id) {
        return serviceCatalogService.integration(id);
    }

    @GetMapping("/{id}/health-history")
    public ServiceDtos.HealthHistory healthHistory(
            @PathVariable Long id,
            @RequestParam(defaultValue = "24") int hours) {
        return serviceCatalogService.healthHistory(id, hours);
    }

    @PostMapping("/{id}/credentials")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ServiceDtos.CredentialCreated> createCredential(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ServiceDtos.CreateCredentialRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED).body(serviceCatalogService.createCredential(
                id, request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @DeleteMapping("/{id}/credentials/{credentialId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceDtos.CredentialView revokeCredential(
            @PathVariable Long id,
            @PathVariable Long credentialId,
            HttpServletRequest httpRequest) {
        return serviceCatalogService.revokeCredential(
                id, credentialId, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PatchMapping("/{id}/ingestion")
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceDtos.IntegrationView setIngestion(
            @PathVariable Long id,
            @RequestBody IngestionToggle request,
            HttpServletRequest httpRequest) {
        return serviceCatalogService.setIngestionEnabled(
                id, request.enabled(), currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ServiceDtos.ServiceSummary> create(
            @Valid @RequestBody ServiceDtos.ServiceRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(serviceCatalogService.create(request, currentUser.require(), WebRequests.clientIp(httpRequest)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceDtos.ServiceSummary update(
            @PathVariable Long id,
            @Valid @RequestBody ServiceDtos.ServiceRequest request,
            HttpServletRequest httpRequest) {
        return serviceCatalogService.update(id, request, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceDtos.ServiceSummary archive(@PathVariable Long id, HttpServletRequest httpRequest) {
        return serviceCatalogService.archive(id, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    @PostMapping("/{id}/health-check")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public ServiceDtos.HealthCheckResponse healthCheck(@PathVariable Long id, HttpServletRequest httpRequest) {
        return serviceCatalogService.runHealthCheck(id, currentUser.require(), WebRequests.clientIp(httpRequest));
    }

    public record IngestionToggle(boolean enabled) {
    }
}
