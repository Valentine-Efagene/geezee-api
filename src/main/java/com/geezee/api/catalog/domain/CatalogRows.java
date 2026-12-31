package com.geezee.api.catalog.domain;

import java.util.List;

public final class CatalogRows {
    private CatalogRows() {}

    public record Product(String id, String slug, String name, String description, String careGuide, String deliveryInfo, String texture, String colour, String laceType, boolean isNewSeason, String status, boolean takesPreOrders) {}

    public record Collection(String slug, String name, String description) {}

    public record Media(String id, String url, String alt, String kind, String colour) {}

    /** {@code listPriceKobo} is the price outside a sale. {@code optionLabel} names the colour too when the product comes in several. */
    public record Variant(String id, String sku, String label, String length, String density, int priceKobo, int stock, boolean isDefault,
            String colour, String optionLabel, int listPriceKobo) {}

    public record ListMedia(String productId, String url, String kind, String colour) {}

    public record ListVariant(String productId, int priceKobo, int stock, String colour, int listPriceKobo) {}

    public record CollectionLink(String productId, String slug) {}

    public record ProductFilter(String texture, String colour, String laceType, List<String> productIds, String availability,
            String length, Integer minPriceKobo, Integer maxPriceKobo) {}

    public record Filters(List<Integer> lengths, Integer minPriceKobo, Integer maxPriceKobo) {}
}
