package com.opspilot.sample.checkout;

import com.opspilot.sample.catalog.Product;
import com.opspilot.sample.catalog.ProductCatalog;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    private final ProductCatalog catalog;
    private final Tracer tracer;
    private final Counter checkoutCounter;
    private final Counter failureCounter;
    private final Timer checkoutTimer;

    public CheckoutService(ProductCatalog catalog, Tracer tracer, MeterRegistry meterRegistry) {
        this.catalog = catalog;
        this.tracer = tracer;
        this.checkoutCounter = Counter.builder("sample.checkout.requests")
                .description("Checkout attempts handled by the sample service")
                .register(meterRegistry);
        this.failureCounter = Counter.builder("sample.checkout.failures")
                .description("Checkout attempts that failed")
                .register(meterRegistry);
        this.checkoutTimer = Timer.builder("sample.checkout.duration")
                .description("Checkout processing duration")
                .register(meterRegistry);
    }

    public CheckoutResult checkout(String productId, int quantity) {
        checkoutCounter.increment();
        long startedNanos = System.nanoTime();
        Span span = tracer.spanBuilder("checkout.process")
                .setAttribute(AttributeKey.stringKey("product.id"), productId)
                .setAttribute(AttributeKey.longKey("order.quantity"), (long) quantity)
                .startSpan();

        try (Scope scope = span.makeCurrent()) {
            Product product = catalog.findById(productId).orElse(null);
            if (product == null) {
                failureCounter.increment();
                span.setStatus(StatusCode.ERROR, "unknown product");
                throw new UnknownProductException("Unknown product: " + productId);
            }
            if (quantity > product.stock()) {
                failureCounter.increment();
                span.setStatus(StatusCode.ERROR, "insufficient stock");
                throw new InsufficientStockException(
                        "Only " + product.stock() + " units of " + product.name() + " remain");
            }

            simulatePaymentLatency();
            long total = product.priceCents() * quantity;
            String orderId = "ord-" + UUID.randomUUID().toString().substring(0, 8);
            long processingMs = elapsedMs(startedNanos);

            log.info("Checkout accepted order={} product={} quantity={} totalCents={} processingMs={}",
                    orderId, product.id(), quantity, total, processingMs);

            return new CheckoutResult(orderId, product.id(), quantity, total, processingMs);
        } catch (RuntimeException exception) {
            span.recordException(exception);
            span.setStatus(StatusCode.ERROR, exception.getClass().getSimpleName());
            log.error("Checkout failed for product={} quantity={}: {}",
                    productId, quantity, exception.getMessage(), exception);
            throw exception;
        } finally {
            span.end();
            checkoutTimer.record(elapsedMs(startedNanos), TimeUnit.MILLISECONDS);
        }
    }

    /** Slow but valid downstream call: keeps the scenario realistic rather than faking a delay. */
    public CheckoutResult slowCheckout(String productId, int quantity, long delayMs) {
        long started = System.currentTimeMillis();
        try {
            Thread.sleep(Math.max(0, Math.min(delayMs, 10_000)));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("slow checkout interrupted", exception);
        }
        CheckoutResult result = checkout(productId, quantity);
        long totalMs = System.currentTimeMillis() - started;
        log.warn("Slow checkout request completed in {} ms for product={}", totalMs, productId);
        return new CheckoutResult(result.orderId(), result.productId(), result.quantity(),
                result.totalCents(), totalMs);
    }

    private void simulatePaymentLatency() {
        try {
            Thread.sleep(8);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private long elapsedMs(long startNanos) {
        return Math.max(0, (System.nanoTime() - startNanos) / 1_000_000);
    }

    public record CheckoutResult(
            String orderId, String productId, int quantity, long totalCents, long processingMs) {
    }

    public static class UnknownProductException extends RuntimeException {
        public UnknownProductException(String message) {
            super(message);
        }
    }

    public static class InsufficientStockException extends RuntimeException {
        public InsufficientStockException(String message) {
            super(message);
        }
    }
}
