package com.opspilot.sample.web;

import com.opspilot.sample.checkout.CheckoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> validation(MethodArgumentNotValidException exception) {
        Map<String, String> details = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> details.putIfAbsent(error.getField(), error.getDefaultMessage()));
        log.warn("Checkout validation failed: {}", details);
        return body(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Request payload is invalid", details);
    }

    @ExceptionHandler(CheckoutService.UnknownProductException.class)
    public ResponseEntity<Map<String, Object>> unknownProduct(CheckoutService.UnknownProductException exception) {
        log.warn("Checkout rejected: {}", exception.getMessage());
        return body(HttpStatus.NOT_FOUND, "UNKNOWN_PRODUCT", exception.getMessage(), Map.of());
    }

    @ExceptionHandler(CheckoutService.InsufficientStockException.class)
    public ResponseEntity<Map<String, Object>> insufficientStock(CheckoutService.InsufficientStockException exception) {
        log.warn("Checkout rejected: {}", exception.getMessage());
        return body(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", exception.getMessage(), Map.of());
    }

    @ExceptionHandler(SimulationController.DatabaseTimeoutException.class)
    public ResponseEntity<Map<String, Object>> databaseTimeout(SimulationController.DatabaseTimeoutException exception) {
        log.error("Database connection timeout while serving request", exception);
        return body(HttpStatus.SERVICE_UNAVAILABLE, "DATABASE_TIMEOUT", exception.getMessage(), Map.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> unexpected(Exception exception) {
        log.error("Unhandled application error: {}", exception.getMessage(), exception);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "The sample service failed to process the request", Map.of());
    }

    private ResponseEntity<Map<String, Object>> body(
            HttpStatus status, String code, String message, Map<String, String> details) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("timestamp", Instant.now().toString());
        payload.put("status", status.value());
        payload.put("code", code);
        payload.put("message", message);
        if (!details.isEmpty()) {
            payload.put("details", details);
        }
        payload.put("traceId", MDC.get("traceId"));
        return ResponseEntity.status(status).body(payload);
    }
}
