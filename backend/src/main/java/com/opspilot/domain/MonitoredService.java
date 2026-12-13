package com.opspilot.domain;

import com.opspilot.domain.enums.HealthStatus;
import com.opspilot.domain.enums.ServiceEnvironment;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(name = "services", uniqueConstraints = @UniqueConstraint(
        name = "uk_services_organization_name", columnNames = {"organization_id", "name"}))
public class MonitoredService extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", nullable = false, length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "environment", nullable = false, length = 20)
    private ServiceEnvironment environment;

    @Column(name = "owning_team", nullable = false, length = 120)
    private String owningTeam;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", nullable = false, length = 20)
    private HealthStatus healthStatus = HealthStatus.HEALTHY;

    @Column(name = "last_health_check_at")
    private Instant lastHealthCheckAt;

    @Column(name = "archived", nullable = false)
    private boolean archived = false;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @Column(name = "last_telemetry_at")
    private Instant lastTelemetryAt;

    @Column(name = "ingestion_enabled", nullable = false)
    private boolean ingestionEnabled = true;

    @Column(name = "last_ingestion_error_at")
    private Instant lastIngestionErrorAt;

    @Column(name = "last_ingestion_error", length = 300)
    private String lastIngestionError;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public ServiceEnvironment getEnvironment() {
        return environment;
    }

    public void setEnvironment(ServiceEnvironment environment) {
        this.environment = environment;
    }

    public String getOwningTeam() {
        return owningTeam;
    }

    public void setOwningTeam(String owningTeam) {
        this.owningTeam = owningTeam;
    }

    public HealthStatus getHealthStatus() {
        return healthStatus;
    }

    public void setHealthStatus(HealthStatus healthStatus) {
        this.healthStatus = healthStatus;
    }

    public Instant getLastHealthCheckAt() {
        return lastHealthCheckAt;
    }

    public void setLastHealthCheckAt(Instant lastHealthCheckAt) {
        this.lastHealthCheckAt = lastHealthCheckAt;
    }

    public boolean isArchived() {
        return archived;
    }

    public void setArchived(boolean archived) {
        this.archived = archived;
    }

    public Organization getOrganization() {
        return organization;
    }

    public void setOrganization(Organization organization) {
        this.organization = organization;
    }

    public Long getOrganizationId() {
        return organization == null ? null : organization.getId();
    }

    public Instant getLastTelemetryAt() {
        return lastTelemetryAt;
    }

    public void setLastTelemetryAt(Instant lastTelemetryAt) {
        this.lastTelemetryAt = lastTelemetryAt;
    }

    public boolean isIngestionEnabled() {
        return ingestionEnabled;
    }

    public void setIngestionEnabled(boolean ingestionEnabled) {
        this.ingestionEnabled = ingestionEnabled;
    }

    public Instant getLastIngestionErrorAt() {
        return lastIngestionErrorAt;
    }

    public void setLastIngestionErrorAt(Instant lastIngestionErrorAt) {
        this.lastIngestionErrorAt = lastIngestionErrorAt;
    }

    public String getLastIngestionError() {
        return lastIngestionError;
    }

    public void setLastIngestionError(String lastIngestionError) {
        this.lastIngestionError = lastIngestionError;
    }
}
