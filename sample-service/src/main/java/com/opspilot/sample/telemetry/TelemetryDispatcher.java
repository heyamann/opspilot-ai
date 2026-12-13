package com.opspilot.sample.telemetry;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Drains the telemetry buffer and POSTs it to the OpsPilot ingestion endpoints
 * using the service credential. This is the only outbound path; nothing is
 * written into OpsPilot's database directly.
 */
@Component
public class TelemetryDispatcher {

    private static final Logger log = LoggerFactory.getLogger(TelemetryDispatcher.class);

    private final TelemetryBuffer buffer;
    private final TelemetryProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public TelemetryDispatcher(
            TelemetryBuffer buffer, TelemetryProperties properties, ObjectMapper objectMapper) {
        this.buffer = buffer;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Scheduled(fixedDelayString = "${opspilot.telemetry.export-interval-ms:2000}")
    public void flush() {
        if (!properties.deliveryConfigured()) {
            return;
        }
        send("/logs", "records", buffer.drainLogs(properties.getMaxBatchSize()), buffer::restoreLogs);
        send("/events", "events", buffer.drainEvents(properties.getMaxBatchSize()), buffer::restoreEvents);
        send("/metrics", "metrics", buffer.drainMetrics(properties.getMaxBatchSize()), buffer::restoreMetrics);
    }

    private void send(
            String path,
            String field,
            List<Map<String, Object>> batch,
            java.util.function.Consumer<List<Map<String, Object>>> restore) {
        if (batch.isEmpty()) {
            return;
        }
        try {
            String body = objectMapper.writeValueAsString(Map.of(field, batch));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(trimTrailingSlash(properties.getEndpoint()) + path))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("X-Ingestion-Key", properties.getIngestionKey())
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                buffer.recordDelivery(batch.size());
                log.debug("Delivered {} records to {}{} ({})", batch.size(), properties.getEndpoint(), path,
                        response.statusCode());
            } else {
                restore.accept(batch);
                buffer.recordFailure("HTTP " + response.statusCode() + " from " + path + ": "
                        + truncate(response.body(), 300));
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            restore.accept(batch);
            buffer.recordFailure("interrupted while delivering telemetry");
        } catch (Exception exception) {
            restore.accept(batch);
            buffer.recordFailure(exception.getClass().getSimpleName() + ": " + truncate(exception.getMessage(), 300));
        }
    }

    private String trimTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
