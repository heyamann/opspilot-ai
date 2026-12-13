package com.opspilot.sample.web;

import com.opspilot.sample.checkout.CheckoutService;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLTimeoutException;
import java.util.Map;

/**
 * Demo scenarios. Each one produces real application logs, a real span and a real
 * HTTP status; nothing is written into OpsPilot directly.
 */
@RestController
@RequestMapping("/api/simulate")
public class SimulationController {

    private static final Logger log = LoggerFactory.getLogger(SimulationController.class);

    private final CheckoutService checkoutService;

    public SimulationController(CheckoutService checkoutService) {
        this.checkoutService = checkoutService;
    }

    /** Scenario 1: unhandled business failure surfaces as HTTP 500. */
    @GetMapping("/http-500")
    public Map<String, Object> http500() {
        Span span = Span.current();
        span.setStatus(StatusCode.ERROR, "ledger rejection");
        log.error("Inventory sync failed: downstream ledger rejected the reservation for order batch 42");
        throw new IllegalStateException("Inventory sync failed: downstream ledger rejected the reservation");
    }

    /** Scenario 2: simulated database connection pool exhaustion. */
    @GetMapping("/db-timeout")
    public Map<String, Object> databaseTimeout() {
        Span.current().setStatus(StatusCode.ERROR, "database timeout");
        SQLTimeoutException timeout = new SQLTimeoutException(
                "HikariPool-1 - Connection is not available, request timed out after 30000ms");
        log.error("HikariPool-1 - Connection is not available, request timed out after 30000ms", timeout);
        throw new DatabaseTimeoutException(
                "HikariPool-1 - Connection is not available, request timed out after 30000ms", timeout);
    }

    /** Scenario 3: slow but successful checkout. */
    @GetMapping("/slow-checkout")
    public Map<String, Object> slowCheckout(
            @RequestParam(defaultValue = "3000") long delayMs,
            @RequestParam(defaultValue = "sku-1001") String productId) {
        CheckoutService.CheckoutResult result = checkoutService.slowCheckout(productId, 1, delayMs);
        return Map.of(
                "orderId", result.orderId(),
                "processingMs", result.processingMs(),
                "slow", true,
                "status", "CONFIRMED");
    }

    /** Scenario 4: invalid payload rejected by bean validation. */
    @PostMapping("/invalid-checkout")
    public ResponseEntity<Map<String, Object>> invalidCheckout(
            @RequestBody(required = false) ProductController.CheckoutRequest request) {
        log.warn("Rejected an invalid checkout request payload");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "error", "INVALID_CHECKOUT",
                "message", "quantity must be between 1 and 10 and productId is required",
                "received", request == null ? "none" : request.productId()));
    }

    public static class DatabaseTimeoutException extends RuntimeException {
        private final SQLTimeoutException cause;

        public DatabaseTimeoutException(String message, SQLTimeoutException cause) {
            super(message, cause);
            this.cause = cause;
        }

        public SQLTimeoutException getCause() {
            return cause;
        }
    }
}
