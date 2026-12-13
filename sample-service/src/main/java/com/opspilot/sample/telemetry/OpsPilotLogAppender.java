package com.opspilot.sample.telemetry;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import org.slf4j.MDC;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Real structured logging path: every application log line is captured with its
 * logger, level, MDC trace/span ids and (optional) stack trace, then forwarded to
 * OpsPilot through the authenticated ingestion API.
 *
 * <p>The appender never forwards its own delivery logs, and the buffer drops
 * credential-shaped attribute keys before transmission.</p>
 */
public class OpsPilotLogAppender extends AppenderBase<ILoggingEvent> {

    private static final String APPENDER_NAME = "OPSPILOT_TELEMETRY";

    @Override
    protected void append(ILoggingEvent event) {
        TelemetryBuffer buffer = TelemetryBuffer.current();
        if (buffer == null || event.getLoggerName() == null) {
            return;
        }
        if (event.getLoggerName().startsWith("com.opspilot.sample.telemetry")) {
            return;
        }
        if (!event.getLevel().isGreaterOrEqual(Level.INFO)) {
            return;
        }

        Map<String, Object> record = new LinkedHashMap<>();
        record.put("timestamp", Instant.ofEpochMilli(event.getTimeStamp()).toString());
        record.put("level", mapLevel(event.getLevel()));
        record.put("message", event.getFormattedMessage());
        record.put("logger", event.getLoggerName());
        record.put("eventType", "APPLICATION_LOG");

        String traceId = MDC.get("traceId");
        String spanId = MDC.get("spanId");
        if (traceId != null && !traceId.isBlank()) {
            record.put("traceId", traceId);
        }
        if (spanId != null && !spanId.isBlank()) {
            record.put("spanId", spanId);
        }

        IThrowableProxy throwable = event.getThrowableProxy();
        if (throwable != null) {
            record.put("exceptionClass", throwable.getClassName());
            String message = throwable.getMessage();
            record.put("exceptionMessage", message == null ? throwable.getClassName() : truncate(message, 1900));
            record.put("errorCode", "UNHANDLED_EXCEPTION");
            record.put("attributes", Map.of(
                    "stackTrace", truncate(ThrowableProxyUtil.asString(throwable), 3500),
                    "thread", event.getThreadName()));
        } else {
            record.put("attributes", Map.of("thread", event.getThreadName()));
        }
        buffer.acceptLog(record);
    }

    private String mapLevel(Level level) {
        if (level.isGreaterOrEqual(Level.ERROR)) {
            return "ERROR";
        }
        if (level.isGreaterOrEqual(Level.WARN)) {
            return "WARN";
        }
        if (level.isGreaterOrEqual(Level.INFO)) {
            return "INFO";
        }
        return "DEBUG";
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    @Override
    public void start() {
        super.start();
        addInfo(APPENDER_NAME + " started: application logs are buffered for OpsPilot ingestion");
    }
}
