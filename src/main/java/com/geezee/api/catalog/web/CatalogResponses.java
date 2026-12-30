package com.geezee.api.catalog.web;

import com.geezee.api.catalog.domain.CatalogRows;
import java.util.List;

public final class CatalogResponses {
    private CatalogResponses() {}

    public record Home(String tagline, String heroImageUrl, List<ProductCard> featured, List<ProductCard> newThisSeason, List<Trust> trust) {}

    public record CollectionView(String slug, String name, String description) {
        public static CollectionView from(CatalogRows.Collection row) {
            return new CollectionView(row.slug(), row.name(), row.description());
        }
    }

    /** {@code colour} null means every colour. */
    public record MediaView(String id, String url, String alt, String kind, String colour) {
        public static MediaView from(CatalogRows.Media row) {
            return new MediaView(row.id(), row.url(), row.alt(), row.kind(), row.colour());
        }
    }

    public record VariantView(String id, String sku, String label, String length, String density, int priceKobo, int stock,
            boolean isDefault, String colour, String optionLabel) {
        public static VariantView from(CatalogRows.Variant row) {
            return new VariantView(row.id(), row.sku(), row.label(), row.length(), row.density(), row.priceKobo(), row.stock(),
                    row.isDefault(), row.colour(), row.optionLabel());
        }
    }

    public record Trust(String title, String body) {}

    /** {@code colours} are those its options come in, the main one first. */
    public record ProductCard(String id, String slug, String name, String texture, String colour, String laceType, boolean isNewSeason, String status, boolean comingSoon, String imageUrl, int priceKobo, int maxPriceKobo, List<String> collectionSlugs, boolean inStock, List<String> colours) {}

    public record ProductDetail(String id, String slug, String name, String description, String careGuide, String deliveryInfo, String texture, String colour, String laceType, boolean isNewSeason, String status, boolean comingSoon, List<MediaView> media, List<VariantView> variants, List<String> collectionSlugs, List<String> colours) {}
}
