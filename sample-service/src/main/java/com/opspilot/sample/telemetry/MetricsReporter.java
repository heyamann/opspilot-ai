package com.opspilot.sample.telemetry;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads real Micrometer meters maintained by Spring Boot Actuator and forwards
 * numeric samples. Nothing here is fabricated: values come from the live registry.
 */
@Component
public class MetricsReporter {

    private final MeterRegistry meterRegistry;
    private final TelemetryBuffer buffer;
    private final TelemetryProperties properties;

    public MetricsReporter(
            MeterRegistry meterRegistry, TelemetryBuffer buffer, TelemetryProperties properties) {
        this.meterRegistry = meterRegistry;
        this.buffer = buffer;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${opspilot.telemetry.metrics-interval-ms:15000}")
    public void report() {
        if (!properties.isEnabled()) {
            return;
        }
        meterRegistry.getMeters().forEach(meter -> {
            if (meter instanceof Counter counter) {
                if (allowed(counter.getId().getName())) {
                    sample(counter.getId().getName(), "COUNTER", counter.count(), "count");
                }
            } else if (meter instanceof Gauge gauge) {
                if (allowed(gauge.getId().getName())) {
                    sample(gauge.getId().getName(), "GAUGE", gauge.value(),
                            gauge.getId().getBaseUnit() == null ? "" : gauge.getId().getBaseUnit());
                }
            } else if (meter instanceof Timer timer) {
                if (allowed(timer.getId().getName())) {
                    sample(timer.getId().getName() + ".count", "COUNTER", timer.count(), "requests");
                    sample(timer.getId().getName() + ".mean", "GAUGE",
                            timer.mean(java.util.concurrent.TimeUnit.MILLISECONDS), "ms");
                }
            }
        });
    }

    private boolean allowed(String name) {
        return name.startsWith("http.server.requests")
                || name.startsWith("jvm.memory.used")
                || name.startsWith("jvm.threads.live")
                || name.startsWith("process.uptime")
                || name.startsWith("sample.checkout")
                || name.startsWith("sample.product");
    }

    private void sample(String name, String type, double value, String unit) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return;
        }
        Map<String, Object> metric = new LinkedHashMap<>();
        metric.put("timestamp", Instant.now().toString());
        metric.put("name", name);
        metric.put("type", type);
        metric.put("value", value);
        metric.put("unit", unit);
        metric.put("attributes", Map.of("service", properties.getServiceName()));
        buffer.acceptMetric(metric);
    }
}
