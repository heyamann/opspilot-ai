package com.opspilot.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(
        name = "metric_samples",
        indexes = {
                @Index(name = "idx_metric_samples_service_time", columnList = "service_id, occurred_at"),
                @Index(name = "idx_metric_samples_org", columnList = "organization_id")
        })
public class MetricSample extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false)
    private MonitoredService service;

    @Column(name = "metric_name", nullable = false, length = 120)
    private String metricName;

    @Column(name = "metric_type", nullable = false, length = 20)
    private String metricType;

    @Column(name = "metric_value", nullable = false)
    private double value;

    @Column(name = "unit", length = 40)
    private String unit;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "attributes", columnDefinition = "TEXT")
    private String attributes;

    /** True for seeded demo series; real ingestion always leaves this false. */
    @Column(name = "synthetic", nullable = false)
    private boolean synthetic = false;

    public Organization getOrganization() {
        return organization;
    }

    public void setOrganization(Organization organization) {
        this.organization = organization;
    }

    public MonitoredService getService() {
        return service;
    }

    public void setService(MonitoredService service) {
        this.service = service;
    }

    public String getMetricName() {
        return metricName;
    }

    public void setMetricName(String metricName) {
        this.metricName = metricName;
    }

    public String getMetricType() {
        return metricType;
    }

    public void setMetricType(String metricType) {
        this.metricType = metricType;
    }

    public double getValue() {
        return value;
    }

    public void setValue(double value) {
        this.value = value;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    public String getAttributes() {
        return attributes;
    }

    public boolean isSynthetic() {
        return synthetic;
    }

    public void setSynthetic(boolean synthetic) {
        this.synthetic = synthetic;
    }

    public void setAttributes(String attributes) {
        this.attributes = attributes;
    }
}
