package com.geezee.api.reviews.web;

import java.util.List;

public final class ReviewResponses {
    private ReviewResponses() {}

    public record PublicReview(String id, String authorName, int rating, String body, List<String> photos, String createdAt) {}

    public record ProductReviews(int count, double average, List<PublicReview> items) {}

    /** {@code rating} and the rest are null until it has been reviewed. */
    public record Reviewable(String productId, String productName, String slug, String status, Integer rating, String body, List<String> photos) {}

    public record AdminReview(String id, String productName, String productSlug, String orderId, String authorName, int rating,
            String body, List<String> photos, String status, String createdAt) {}
}
