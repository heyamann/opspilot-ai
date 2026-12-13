package com.opspilot.telemetry;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class Telemetry {

    private final MeterRegistry meterRegistry;

    public Telemetry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordInvestigation(long durationMs, int confidence) {
        meterRegistry.timer("opspilot.investigation.duration").record(durationMs, TimeUnit.MILLISECONDS);
        meterRegistry.counter("opspilot.investigation.completed").increment();
        meterRegistry.summary("opspilot.investigation.confidence").record(confidence);
    }

    public void recordInvestigationFailure() {
        meterRegistry.counter("opspilot.investigation.failed").increment();
    }

    public void recordToolExecution(String toolKey, long durationMs) {
        meterRegistry.timer("opspilot.tool.duration", "tool", toolKey).record(durationMs, TimeUnit.MILLISECONDS);
        meterRegistry.counter("opspilot.tool.executions", "tool", toolKey).increment();
    }
}
