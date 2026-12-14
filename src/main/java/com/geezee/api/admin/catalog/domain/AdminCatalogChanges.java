package com.geezee.api.admin.catalog.domain;

public final class AdminCatalogChanges {
    private AdminCatalogChanges() {}

    public record ProductEdit(
            String slug,
            String name,
            String colour,
            String description,
            String careGuide,
            String deliveryInfo,
            String texture,
            String laceType,
            Boolean isNewSeason,
            Integer featuredSortOrder,
            boolean featuredSortOrderPresent) {}

    public record VariantEdit(String sku, String label, String length, String density, Integer priceKobo, Integer stock, Boolean isDefault) {}

    public record MediaEdit(String alt, Integer sortOrder, String url, String kind) {}
}
