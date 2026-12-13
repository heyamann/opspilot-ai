package com.opspilot.sample.catalog;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class ProductCatalog {

    private final List<Product> products = List.of(
            new Product("sku-1001", "Mechanical Keyboard", "peripherals", 12900, 42),
            new Product("sku-1002", "27-inch Monitor", "displays", 34900, 12),
            new Product("sku-1003", "USB-C Dock", "peripherals", 18900, 7),
            new Product("sku-1004", "Noise-cancelling Headphones", "audio", 27900, 23),
            new Product("sku-1005", "Laptop Stand", "accessories", 4900, 88));

    public List<Product> findAll() {
        return products;
    }

    public Optional<Product> findById(String id) {
        return products.stream().filter(product -> product.id().equalsIgnoreCase(id)).findFirst();
    }
}
