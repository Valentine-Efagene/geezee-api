package com.geezee.api.admin.catalog.web;

public final class AdminCatalogResponses {
    private AdminCatalogResponses() {}

    public record ProductListItem(String id, String slug, String name, String texture, String colour, String laceType, boolean isNewSeason,
            boolean isPublished, String status, String imageUrl, int priceKobo, long stockTotal, long waitlistCount) {}

    public record CollectionListItem(String id, String slug, String name, int sortOrder) {}
}
