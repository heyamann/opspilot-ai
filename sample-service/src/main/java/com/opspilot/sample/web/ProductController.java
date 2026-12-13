package com.opspilot.sample.web;

import com.opspilot.sample.catalog.Product;
import com.opspilot.sample.catalog.ProductCatalog;
import com.opspilot.sample.checkout.CheckoutService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ProductController {

    private final ProductCatalog catalog;
    private final CheckoutService checkoutService;

    public ProductController(ProductCatalog catalog, CheckoutService checkoutService) {
        this.catalog = catalog;
        this.checkoutService = checkoutService;
    }

    @GetMapping("/products")
    public List<Product> products() {
        return catalog.findAll();
    }

    @PostMapping("/checkout")
    public Map<String, Object> checkout(@Valid @RequestBody CheckoutRequest request) {
        CheckoutService.CheckoutResult result =
                checkoutService.checkout(request.productId(), request.quantity());
        return Map.of(
                "orderId", result.orderId(),
                "productId", result.productId(),
                "quantity", result.quantity(),
                "totalCents", result.totalCents(),
                "processingMs", result.processingMs(),
                "traceId", MDC.get("traceId") == null ? "" : MDC.get("traceId"),
                "status", "CONFIRMED");
    }

    public record CheckoutRequest(
            @NotBlank String productId,
            @Min(1) @Max(10) int quantity,
            @Email String email) {
    }
}
