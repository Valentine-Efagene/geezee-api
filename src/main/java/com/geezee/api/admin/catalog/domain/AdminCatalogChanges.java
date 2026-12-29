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

    /**
     * {@code id} names an existing row when a whole variant list is saved; otherwise null.
     * {@code expectedStock} is the stock the editor started from, so pieces sold since are not put back on sale.
     */
    public record VariantEdit(String id, String sku, String label, String length, String density, Integer priceKobo, Integer stock,
                              Boolean isDefault, Integer expectedStock) {
        public VariantEdit withStock(int value) {
            return new VariantEdit(id, sku, label, length, density, priceKobo, value, isDefault, expectedStock);
        }
    }

    public record MediaEdit(String alt, Integer sortOrder, String url, String kind) {}
}
