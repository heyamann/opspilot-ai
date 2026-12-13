package com.opspilot.sample.web;

import com.opspilot.sample.catalog.ProductCatalog;
import com.opspilot.sample.telemetry.TelemetryBuffer;
import com.opspilot.sample.telemetry.TelemetryProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class HealthController {

    private final TelemetryProperties properties;
    private final TelemetryBuffer buffer;
    private final ProductCatalog catalog;

    public HealthController(
            TelemetryProperties properties, TelemetryBuffer buffer, ProductCatalog catalog) {
        this.properties = properties;
        this.buffer = buffer;
        this.catalog = catalog;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> telemetry = new LinkedHashMap<>();
        telemetry.put("enabled", properties.isEnabled());
        telemetry.put("deliveryConfigured", properties.deliveryConfigured());
        telemetry.put("endpoint", properties.getEndpoint());
        telemetry.put("serviceName", properties.getServiceName());
        telemetry.put("environment", properties.getEnvironment());
        telemetry.put("acceptedLogs", buffer.acceptedLogs());
        telemetry.put("acceptedEvents", buffer.acceptedEvents());
        telemetry.put("acceptedMetrics", buffer.acceptedMetrics());
        telemetry.put("delivered", buffer.delivered());
        telemetry.put("dropped", buffer.dropped());
        telemetry.put("failedDeliveries", buffer.failedDeliveries());
        telemetry.put("pending", buffer.pending());
        telemetry.put("lastError", buffer.lastError());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("service", "sample-service");
        body.put("uptimeSeconds", Duration.ofMillis(
                ManagementFactory.getRuntimeMXBean().getUptime()).toSeconds());
        body.put("products", catalog.findAll().size());
        body.put("telemetry", telemetry);
        return body;
    }
}
