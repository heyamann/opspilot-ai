package com.opspilot.sample.telemetry;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.util.ArrayList;
import java.util.List;

@Configuration
public class TelemetryConfiguration {

    private static final Logger log = LoggerFactory.getLogger(TelemetryConfiguration.class);

    @Bean
    public TelemetryBuffer telemetryBuffer() {
        return new TelemetryBuffer();
    }

    /**
     * Spans are exported to the OpsPilot authenticated ingestion adapter and, if an
     * OTLP endpoint is configured, to a standard OpenTelemetry Collector as well.
     */
    @Bean(destroyMethod = "close")
    public SdkTracerProvider sdkTracerProvider(
            TelemetryBuffer buffer,
            TelemetryProperties properties,
            org.springframework.core.env.Environment environment) {

        List<SpanExporter> exporters = new ArrayList<>();
        exporters.add(new OpsPilotSpanExporter(buffer, properties));

        if (properties.getOtlpTracesEndpoint() != null && !properties.getOtlpTracesEndpoint().isBlank()) {
            exporters.add(OtlpHttpSpanExporter.builder()
                    .setEndpoint(properties.getOtlpTracesEndpoint())
                    .build());
            log.info("Standard OTLP trace export enabled: {}", properties.getOtlpTracesEndpoint());
        } else if (!properties.deliveryConfigured()) {
            log.warn("OPSPILOT_INGESTION_KEY is not set: spans are created but not delivered to OpsPilot");
        }

        SdkTracerProvider provider = SdkTracerProvider.builder()
                .setResource(Resource.getDefault().toBuilder()
                        .put(io.opentelemetry.api.common.AttributeKey.stringKey("service.name"),
                                properties.getServiceName())
                        .put(io.opentelemetry.api.common.AttributeKey.stringKey("service.version"),
                                environment.getProperty("info.app.version", "1.0.0"))
                        .put(io.opentelemetry.api.common.AttributeKey.stringKey("deployment.environment"),
                                properties.getEnvironment())
                        .build())
                .addSpanProcessor(BatchSpanProcessor.builder(SpanExporter.composite(exporters))
                        .setScheduleDelay(java.time.Duration.ofMillis(
                                Math.max(500, properties.getExportIntervalMs())))
                        .build())
                .build();
        return provider;
    }

    @Bean
    public OpenTelemetry openTelemetry(SdkTracerProvider tracerProvider) {
        return OpenTelemetrySdk.builder().setTracerProvider(tracerProvider).build();
    }

    @Bean
    public Tracer tracer(OpenTelemetry openTelemetry) {
        return openTelemetry.getTracer("com.opspilot.sample-service");
    }

    @Bean
    public FilterRegistrationBean<RequestTracingFilter> tracingFilter(Tracer tracer) {
        FilterRegistrationBean<RequestTracingFilter> registration =
                new FilterRegistrationBean<>(new RequestTracingFilter(tracer));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
