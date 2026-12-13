package com.opspilot.sample.telemetry;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "opspilot.telemetry")
public class TelemetryProperties {

    /** Master switch. Telemetry is collected locally even when delivery is disabled. */
    private boolean enabled = true;

    /** Base ingestion URL, for example http://localhost:8080/api/ingestion/v1 */
    private String endpoint = "http://localhost:8080/api/ingestion/v1";

    /** Service ingestion credential created in OpsPilot. Never a user JWT. */
    private String ingestionKey = "";

    private String serviceName = "sample-service";
    private String environment = "STAGING";
    private long exportIntervalMs = 2000;
    private int maxBatchSize = 100;

    /** Optional standard OTLP/HTTP endpoint (for example http://localhost:4318/v1/traces). */
    private String otlpTracesEndpoint = "";

    private boolean forwardInfoLogs = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getIngestionKey() {
        return ingestionKey;
    }

    public void setIngestionKey(String ingestionKey) {
        this.ingestionKey = ingestionKey;
    }

    public String getServiceName() {
        return serviceName;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }

    public String getEnvironment() {
        return environment;
    }

    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    public long getExportIntervalMs() {
        return exportIntervalMs;
    }

    public void setExportIntervalMs(long exportIntervalMs) {
        this.exportIntervalMs = exportIntervalMs;
    }

    public int getMaxBatchSize() {
        return maxBatchSize;
    }

    public void setMaxBatchSize(int maxBatchSize) {
        this.maxBatchSize = maxBatchSize;
    }

    public String getOtlpTracesEndpoint() {
        return otlpTracesEndpoint;
    }

    public void setOtlpTracesEndpoint(String otlpTracesEndpoint) {
        this.otlpTracesEndpoint = otlpTracesEndpoint;
    }

    public boolean isForwardInfoLogs() {
        return forwardInfoLogs;
    }

    public void setForwardInfoLogs(boolean forwardInfoLogs) {
        this.forwardInfoLogs = forwardInfoLogs;
    }

    public boolean deliveryConfigured() {
        return enabled && ingestionKey != null && !ingestionKey.isBlank();
    }
}
