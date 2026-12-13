package com.opspilot.sample.catalog;

public record Product(String id, String name, String category, long priceCents, int stock) {
}
