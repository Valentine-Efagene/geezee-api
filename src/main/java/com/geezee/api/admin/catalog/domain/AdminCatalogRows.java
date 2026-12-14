package com.geezee.api.admin.catalog.domain;

public final class AdminCatalogRows {
    private AdminCatalogRows() {}

    public record Product(String id, String slug, String name, String description, String careGuide, String deliveryInfo, String texture,
            String colour, String laceType, boolean isNewSeason, boolean isPublished, String status, Integer featuredSortOrder) {}

    public record ProductSummary(String id, String slug, String name, String texture, String colour, String laceType, boolean isNewSeason,
            boolean isPublished, String status, String imageUrl, int priceKobo, long stockTotal, long waitlistCount) {}

    public record Collection(String id, String slug, String name, int sortOrder) {}
}
