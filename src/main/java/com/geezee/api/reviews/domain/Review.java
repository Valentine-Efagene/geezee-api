package com.geezee.api.reviews.domain;

import java.time.Instant;
import java.util.List;

public record Review(String id, String productId, String productName, String productSlug, String orderId, String authorName, int rating,
        String body, List<String> photos, String status, Instant createdAt) {
    /** Something on an order that can be reviewed. */
    public record Bought(String productId, String name, String slug) {}

    public record Summary(int count, double average) {}
}
