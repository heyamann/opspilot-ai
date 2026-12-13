package com.opspilot.sample.telemetry;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An OpenTelemetry {@link SpanExporter} implementation that translates spans into
 * OpsPilot ingestion events. This is the documented "authenticated ingestion
 * adapter" path: OTLP is not accepted by OpsPilot directly, so the exporter maps
 * the standard span model onto the ingestion API while preserving trace and span
 * identifiers for correlation.
 */
public class OpsPilotSpanExporter implements SpanExporter {

    private final TelemetryBuffer buffer;
    private final TelemetryProperties properties;

    public OpsPilotSpanExporter(TelemetryBuffer buffer, TelemetryProperties properties) {
        this.buffer = buffer;
        this.properties = properties;
    }

    @Override
    public CompletableResultCode export(Collection<SpanData> spans) {
        for (SpanData span : spans) {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("timestamp", Instant.ofEpochSecond(
                    0, span.getEndEpochNanos()).toString());
            event.put("name", span.getName());
            event.put("eventType", "SPAN");
            event.put("severity", span.getStatus().getStatusCode() == io.opentelemetry.api.trace.StatusCode.ERROR
                    ? "ERROR"
                    : "INFO");
            event.put("traceId", span.getSpanContext().getTraceId());
            event.put("spanId", span.getSpanContext().getSpanId());
            event.put("durationMs", (int) Math.max(0,
                    (span.getEndEpochNanos() - span.getStartEpochNanos()) / 1_000_000));
            event.put("dedupeKey", "span-" + span.getSpanContext().getTraceId()
                    + "-" + span.getSpanContext().getSpanId());
            event.put("environment", properties.getEnvironment());

            String httpStatus = span.getAttributes().get(AttributeKey.stringKey("http.response.status_code"));
            if (httpStatus != null) {
                try {
                    event.put("httpStatus", Integer.parseInt(httpStatus));
                } catch (NumberFormatException ignored) {
                    // leave the attribute out; OpsPilot will still store the span event
                }
            }

            Map<String, Object> attributes = new LinkedHashMap<>();
            attributes.put("spanKind", span.getKind().name());
            attributes.put("service", properties.getServiceName());
            span.getAttributes().forEach((key, value) -> attributes.put(key.getKey(), String.valueOf(value)));
            event.put("attributes", attributes);

            if (span.getStatus().getStatusCode() == io.opentelemetry.api.trace.StatusCode.ERROR) {
                event.put("message", "Span " + span.getName() + " completed with an error");
                event.put("exceptionClass", "SpanError");
            }

            buffer.acceptEvent(event);
        }
        return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode flush() {
        return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode shutdown() {
        return CompletableResultCode.ofSuccess();
    }

    List<String> exportedNames(Collection<SpanData> spans) {
        return spans.stream().map(SpanData::getName).toList();
    }
}
