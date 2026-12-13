package com.opspilot.sample.telemetry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded queue decoupling request threads from the ingestion HTTP calls.
 * The OpsPilot adapter is an authenticated exporter: span and log data are
 * translated into OpsPilot's ingestion payloads and delivered in batches.
 */
@Component
public class TelemetryBuffer {

    private static final Logger log = LoggerFactory.getLogger(TelemetryBuffer.class);
    private static final int CAPACITY = 5000;

    private final ConcurrentLinkedQueue<Map<String, Object>> logs = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Map<String, Object>> events = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Map<String, Object>> metrics = new ConcurrentLinkedQueue<>();

    private final AtomicLong acceptedLogs = new AtomicLong();
    private final AtomicLong acceptedEvents = new AtomicLong();
    private final AtomicLong acceptedMetrics = new AtomicLong();
    private final AtomicLong delivered = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong failedDeliveries = new AtomicLong();

    private volatile String lastError;

    private static volatile TelemetryBuffer instance;

    public TelemetryBuffer() {
        instance = this;
    }

    public static TelemetryBuffer current() {
        return instance;
    }

    public void acceptLog(Map<String, Object> record) {
        if (logs.size() >= CAPACITY) {
            dropped.incrementAndGet();
            return;
        }
        logs.add(record);
        acceptedLogs.incrementAndGet();
    }

    public void acceptEvent(Map<String, Object> event) {
        if (events.size() >= CAPACITY) {
            dropped.incrementAndGet();
            return;
        }
        events.add(event);
        acceptedEvents.incrementAndGet();
    }

    public void acceptMetric(Map<String, Object> metric) {
        if (metrics.size() >= CAPACITY) {
            dropped.incrementAndGet();
            return;
        }
        metrics.add(metric);
        acceptedMetrics.incrementAndGet();
    }

    public List<Map<String, Object>> drainLogs(int max) {
        return drain(logs, max);
    }

    public List<Map<String, Object>> drainEvents(int max) {
        return drain(events, max);
    }

    public List<Map<String, Object>> drainMetrics(int max) {
        return drain(metrics, max);
    }

    public void restoreLogs(List<Map<String, Object>> records) {
        records.forEach(logs::add);
    }

    public void restoreEvents(List<Map<String, Object>> records) {
        records.forEach(events::add);
    }

    public void restoreMetrics(List<Map<String, Object>> records) {
        records.forEach(metrics::add);
    }

    public void recordDelivery(int count) {
        delivered.addAndGet(count);
        lastError = null;
    }

    public void recordFailure(String message) {
        failedDeliveries.incrementAndGet();
        lastError = message;
        log.warn("Telemetry delivery failed: {}", message);
    }

    private List<Map<String, Object>> drain(ConcurrentLinkedQueue<Map<String, Object>> queue, int max) {
        List<Map<String, Object>> batch = new ArrayList<>();
        for (int index = 0; index < max; index++) {
            Map<String, Object> next = queue.poll();
            if (next == null) {
                break;
            }
            batch.add(next);
        }
        return batch;
    }

    public long acceptedLogs() {
        return acceptedLogs.get();
    }

    public long acceptedEvents() {
        return acceptedEvents.get();
    }

    public long acceptedMetrics() {
        return acceptedMetrics.get();
    }

    public long delivered() {
        return delivered.get();
    }

    public long dropped() {
        return dropped.get();
    }

    public long failedDeliveries() {
        return failedDeliveries.get();
    }

    public String lastError() {
        return lastError;
    }

    public int pending() {
        return logs.size() + events.size() + metrics.size();
    }
}
