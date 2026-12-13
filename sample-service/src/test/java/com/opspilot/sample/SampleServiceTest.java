package com.opspilot.sample;

import com.opspilot.sample.telemetry.TelemetryBuffer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "opspilot.telemetry.enabled=true",
        "opspilot.telemetry.ingestion-key=",
        "opspilot.telemetry.export-interval-ms=600"
})
@AutoConfigureMockMvc
class SampleServiceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TelemetryBuffer buffer;

    @Test
    void healthReportsTelemetryDiagnostics() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.telemetry.serviceName").value("sample-service"));
    }

    @Test
    void productsAreListed() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].id").value("sku-1001"));
    }

    @Test
    void checkoutSucceedsForValidRequest() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"sku-1001\",\"quantity\":2,\"email\":\"buyer@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.totalCents").value(25800))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void invalidCheckoutIsRejectedByValidation() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"\",\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void unknownProductIsNotFound() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"sku-missing\",\"quantity\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("UNKNOWN_PRODUCT"));
    }

    @Test
    void http500ScenarioFailsAndProducesErrorLogs() throws Exception {
        long before = buffer.acceptedLogs();
        mockMvc.perform(get("/api/simulate/http-500"))
                .andExpect(status().isInternalServerError());
        assertThat(buffer.acceptedLogs()).isGreaterThan(before);
    }

    @Test
    void databaseTimeoutScenarioProducesErrorTelemetry() throws Exception {
        long before = buffer.acceptedLogs();
        mockMvc.perform(get("/api/simulate/db-timeout"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DATABASE_TIMEOUT"));
        assertThat(buffer.acceptedLogs()).isGreaterThan(before);
    }

    @Test
    void slowCheckoutCompletesAndLogsAWarning() throws Exception {
        mockMvc.perform(get("/api/simulate/slow-checkout")
                        .param("delayMs", "120")
                        .param("productId", "sku-1003"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slow").value(true))
                .andExpect(jsonPath("$.processingMs").isNumber());
    }

    @Test
    void tracesAreExportedAsEvents() throws Exception {
        mockMvc.perform(get("/api/products")).andExpect(status().isOk());
        // The batch span processor runs on its own schedule; give it a moment.
        long deadline = System.currentTimeMillis() + 4000;
        while (buffer.acceptedEvents() == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertThat(buffer.acceptedEvents()).isGreaterThan(0);
    }
}
