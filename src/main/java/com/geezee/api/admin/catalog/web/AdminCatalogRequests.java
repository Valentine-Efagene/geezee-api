package com.geezee.api.admin.catalog.web;

import com.geezee.api.admin.catalog.domain.AdminCatalogChanges.*;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.PatchField;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.Set;
import static com.geezee.api.web.RequestFields.*;

public final class AdminCatalogRequests {
    private AdminCatalogRequests() {}

    public record ProductRequest(PatchField<String> slug,
            PatchField<String> name,
            PatchField<String> colour,
            PatchField<String> description,
            PatchField<String> careGuide,
            PatchField<String> deliveryInfo,
            PatchField<String> texture,
            PatchField<String> laceType,
            PatchField<Boolean> isNewSeason,
            PatchField<Integer> featuredSortOrder,
            PatchField<String> status,
            PatchField<Boolean> isPublished,
            PatchField<List<VariantRequest>> variants, PatchField<List<String>> collectionSlugs) {
        public ProductEdit edit(boolean create) {
            String validSlug = text(slug, "slug", 1, 80, create);
            if (validSlug != null && !validSlug.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))
                throw new BadRequestException("Invalid slug");
            return new ProductEdit(validSlug, text(name, "name", 1, 200, create), text(colour, "colour", 1, 120, create),
                    text(description, "description", 0, 5000, false), text(careGuide, "careGuide", 0, 5000, false),
                    text(deliveryInfo, "deliveryInfo", 0, 5000, false),
                    option(texture, "texture", Set.of("straight", "wavy", "curly"), create),
                    option(laceType, "laceType", Set.of("13x4", "13x6", "4x4", "5x5", "none"), create),
                    bool(isNewSeason, "isNewSeason"), featuredSortOrder == null ? null : featuredSortOrder.value(),
                    featuredSortOrder != null);
        }

        public String statusValue() { return option(status, "status", Set.of("draft", "coming_soon", "published"), false); }
        public Boolean publishedValue() { return bool(isPublished, "isPublished"); }

        public List<VariantEdit> variantEdits() {
            if (variants == null) return null;
            if (variants.value() == null || variants.value().stream().anyMatch(v -> v == null))
                throw new BadRequestException("Invalid variants");
            return variants.value().stream().map(variant -> variant.edit(true)).toList();
        }

        public List<String> collections() {
            return collectionSlugs == null ? null : stringList(collectionSlugs.value(), "collectionSlugs", false);
        }
    }

    public record VariantRequest(PatchField<String> id,
            PatchField<String> sku,
            PatchField<String> label,
            PatchField<String> length,
            PatchField<String> density,
            PatchField<Integer> priceKobo,
            PatchField<Integer> stock,
            PatchField<Boolean> isDefault,
            PatchField<Integer> expectedStock,
            PatchField<String> colour) {
        public VariantEdit edit(boolean create) {
            return new VariantEdit(id == null ? null : id.value(), text(sku, "sku", 1, 80, create), text(label, "label", 1, 120, create),
                    text(length, "length", 0, 32, false), text(density, "density", 0, 32, false),
                    nonnegative(priceKobo, "priceKobo", create), nonnegative(stock, "stock", false), bool(isDefault, "isDefault"),
                    nonnegative(expectedStock, "expectedStock", false), text(colour, "colour", 1, 120, false));
        }
    }

    public record MediaCreate(PatchField<String> alt, PatchField<Integer> sortOrder,
                              PatchField<String> url, PatchField<String> kind, PatchField<String> colour) {
        public MediaEdit edit() {
            var altValue = text(alt, "alt", 0, 200, false);
            var sort = nonnegative(sortOrder, "sortOrder", false);
            var address = text(url, "url", 1, Integer.MAX_VALUE, true);
            try { if (!Set.of("http", "https").contains(String.valueOf(URI.create(address).getScheme()))) throw new IllegalArgumentException(); }
            catch (IllegalArgumentException ex) { throw new BadRequestException("Invalid url"); }
            return new MediaEdit(altValue, sort, address,
                    kind == null ? "image" : option(kind, "kind", Set.of("image", "video"), true), colourOf(colour), colour != null);
        }
    }

    public record MediaPatch(PatchField<String> alt, PatchField<Integer> sortOrder, PatchField<String> colour) {
        public MediaEdit edit() {
            return new MediaEdit(text(alt, "alt", 0, 200, false), nonnegative(sortOrder, "sortOrder", false), null, null,
                    colourOf(colour), colour != null);
        }
    }

    private static String colourOf(PatchField<String> field) {
        return field == null || field.value() == null || field.value().isBlank() ? null : text(field, "colour", 1, 120, true);
    }

    public record Reorder(@NotNull PatchField<List<String>> mediaIds) {
        public List<String> ids() { return stringList(mediaIds.value(), "mediaIds", true); }
    }

    public record Collections(@NotNull PatchField<List<String>> collectionSlugs) {
        public List<String> slugs() { return stringList(collectionSlugs.value(), "collectionSlugs", false); }
    }

    private static String text(PatchField<String> field, String name, int min, int max, boolean mandatory) {
        return field == null && !mandatory ? null : required(field == null ? null : field.value(), name, min, max);
    }

    private static Boolean bool(PatchField<Boolean> field, String name) {
        if (field == null) return null;
        if (field.value() == null) throw new BadRequestException("Invalid " + name);
        return field.value();
    }

    private static Integer nonnegative(PatchField<Integer> field, String name, boolean mandatory) {
        if (field == null && !mandatory) return null;
        if (field == null || field.value() == null || field.value() < 0) throw new BadRequestException("Invalid " + name);
        return field.value();
    }

    private static String option(PatchField<String> field, String name, Set<String> choices, boolean mandatory) {
        if (field == null && !mandatory) return null;
        if (field == null || field.value() == null || !choices.contains(field.value()))
            throw new BadRequestException("Invalid " + name);
        return field.value();
    }
}
