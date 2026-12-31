package com.geezee.api.admin.catalog.service;

import com.geezee.api.admin.catalog.domain.AdminCatalogChanges.*;
import com.geezee.api.admin.catalog.domain.AdminCatalogRows.*;
import com.geezee.api.admin.catalog.repository.AdminCatalogRepository;
import com.geezee.api.admin.catalog.web.AdminCatalogRequests.*;
import com.geezee.api.admin.catalog.web.AdminProductResponse;
import com.geezee.api.admin.catalog.web.AdminCatalogResponses.*;
import com.geezee.api.catalog.web.CatalogResponses.MediaView;
import com.geezee.api.catalog.web.CatalogResponses.VariantView;
import com.geezee.api.catalog.domain.CatalogRows.Variant;
import com.geezee.api.preorders.service.PreOrders;
import com.geezee.api.web.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntSupplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminCatalogService {
    private final AdminCatalogRepository catalog;
    private final PreOrders preOrders;
    public AdminCatalogService(AdminCatalogRepository catalog, PreOrders preOrders) { this.catalog = catalog; this.preOrders = preOrders; }

    public List<ProductListItem> list() {
        return catalog.products().stream().map(p -> new ProductListItem(p.id(), p.slug(), p.name(), p.texture(), p.colour(),
                p.laceType(), p.isNewSeason(), p.isPublished(), p.status(), p.imageUrl(), p.priceKobo(), p.stockTotal(),
                p.waitlistCount())).toList();
    }

    public AdminProductResponse get(String id) {
        var p = product(id, false);
        var variants = catalog.variants(id);
        return new AdminProductResponse(id, p.slug(), p.name(), p.description(), p.careGuide(), p.deliveryInfo(), p.texture(),
                p.colour(), p.laceType(), p.isNewSeason(), p.isPublished(), p.status(), p.featuredSortOrder(), "coming_soon".equals(p.status()),
                "published".equals(p.status()) && variants.stream().anyMatch(v -> v.priceKobo() > 0 && v.stock() > 0),
                catalog.waitlistCount(id), catalog.media(id).stream().map(MediaView::from).toList(),
                variants.stream().map(VariantView::from).toList(), catalog.slugs(id));
    }

    @Transactional
    public AdminProductResponse save(String id, ProductRequest dto) {
        boolean create = id == null;
        var before = create ? null : product(id, true);
        var edit = dto.edit(create);
        var status = dto.statusValue();
        var isPublished = dto.publishedValue();
        boolean updateStatus = create || status != null || isPublished != null;
        if (status == null) status = updateStatus ? Boolean.TRUE.equals(isPublished) ? "published" : "draft" : before.status();
        var variants = dto.variantEdits();
        var collections = dto.collections();
        if (!create && empty(edit) && variants == null && collections == null && !updateStatus) throw empty();
        if ("coming_soon".equals(status)) {
            if ((collections != null ? collections : create ? List.<String>of() : catalog.slugs(id)).isEmpty())
                throw new BadRequestException("Coming soon products need a collection");
            var description = edit.description() != null ? edit.description() : before == null ? null : before.description();
            if (description == null || description.isBlank()) throw new BadRequestException("Coming soon products need a description");
        }
        if (create || variants != null || "published".equals(status))
            verifyVariants(status, variants != null ? variants.stream().map(VariantEdit::priceKobo).toList() :
                    create ? List.of() : catalog.variants(id).stream().map(Variant::priceKobo).toList());
        String productId = create ? id() : id;
        try {
            if (create) catalog.insertProduct(productId, edit, status, "published".equals(status));
            else catalog.updateProduct(productId, edit, updateStatus ? status : null, "published".equals(status));
        } catch (DuplicateKeyException ex) { throw new ApiStatusException(HttpStatus.CONFLICT, "Slug already in use"); }
        String colour = edit.colour() != null ? edit.colour() : before.colour();
        // Unless some options are still to be in the old main colour, everything in it takes the new name.
        if (!create && !colour.equals(before.colour()) && (colour.equalsIgnoreCase(before.colour()) || variants == null
                || variants.stream().noneMatch(v -> before.colour().equalsIgnoreCase(v.colour()))))
            catalog.renameColour(productId, before.colour(), colour);
        if (variants != null) {
            saveVariants(productId, spelledAlike(variants, List.of(colour)), create ? List.of() : catalog.variants(productId), colour);
            catalog.releasePhotos(productId);
            preOrders.allocate(catalog.variants(productId).stream().map(Variant::id).toList());
        }
        if (collections != null) replace(productId, collections);
        return get(productId);
    }

    @Transactional
    public void delete(String id) {
        if (deleteRows(() -> catalog.deleteProduct(id)) < 1) throw missing("Product");
    }

    @Transactional
    public AdminProductResponse addVariant(String product, VariantRequest dto) {
        var before = product(product, true);
        var status = before.status();
        var edit = spelledAlike(List.of(dto.edit(true)), known(product, before)).get(0);
        boolean isDefault = Boolean.TRUE.equals(edit.isDefault());
        var variant = addVariantRow(product, edit, isDefault, before.colour());
        if (isDefault) catalog.clearOtherDefaults(product, variant);
        verifyStoredVariants(product, status);
        return get(product);
    }

    @Transactional
    public AdminProductResponse updateVariant(String product, String variant, VariantRequest dto) {
        var before = product(product, true);
        var status = before.status();
        var edit = spelledAlike(List.of(dto.edit(false)), known(product, before)).get(0);
        if (edit.sku() == null && edit.label() == null && edit.length() == null && edit.density() == null
                && edit.priceKobo() == null && edit.stock() == null && edit.isDefault() == null && edit.colour() == null) throw empty();
        try {
            if (catalog.updateVariant(variant, product, edit) < 1) throw missing("Variant");
        } catch (DuplicateKeyException ex) { throw skuTaken(); }
        if (Boolean.TRUE.equals(edit.isDefault())) catalog.clearOtherDefaults(product, variant);
        verifyStoredVariants(product, status);
        catalog.releasePhotos(product);
        if (edit.stock() != null) preOrders.allocate(List.of(variant));
        return get(product);
    }

    @Transactional
    public AdminProductResponse deleteVariant(String product, String variant) {
        var status = product(product, true).status();
        if (deleteRows(() -> catalog.deleteVariant(product, variant)) < 1) throw missing("Variant");
        verifyStoredVariants(product, status);
        catalog.releasePhotos(product);
        return get(product);
    }

    @Transactional
    public AdminProductResponse addMedia(String product, MediaCreate dto) {
        product(product, true);
        catalog.insertMedia(id(), product, dto.edit());
        return get(product);
    }

    @Transactional
    public AdminProductResponse updateMedia(String product, String media, MediaPatch dto) {
        product(product, true);
        var edit = dto.edit();
        if (edit.alt() == null && edit.sortOrder() == null && !edit.colourPresent()) throw empty();
        if (catalog.updateMedia(media, product, edit) < 1) throw missing("Media");
        return get(product);
    }

    @Transactional
    public AdminProductResponse deleteMedia(String product, String media) {
        product(product, true);
        if (deleteRows(() -> catalog.deleteMedia(product, media)) < 1) throw missing("Media");
        return get(product);
    }

    @Transactional
    public AdminProductResponse reorder(String id, Reorder dto) {
        product(id, true);
        var ids = dto.ids();
        for (int i = 0; i < ids.size(); i++)
            if (catalog.reorder(id, ids.get(i), i) < 1) throw new NotFoundException("Unknown media on this product");
        return get(id);
    }

    public List<CollectionListItem> collections() {
        return catalog.collections().stream().map(c -> new CollectionListItem(c.id(), c.slug(), c.name(), c.sortOrder())).toList();
    }

    @Transactional
    public void collections(String id, Collections dto) {
        product(id, true);
        replace(id, dto.slugs());
    }

    private void replace(String id, List<String> slugs) {
        var ids = new ArrayList<String>();
        for (String slug : slugs) {
            var collection = catalog.collectionId(slug);
            if (collection == null || ids.contains(collection)) throw new NotFoundException("One or more collections not found");
            ids.add(collection);
        }
        catalog.deleteCollections(id);
        for (var collection : ids) catalog.addCollection(id, collection);
    }

    private Product product(String id, boolean lock) {
        var row = catalog.find(id, lock);
        if (row == null) throw missing("Product");
        return row;
    }

    private List<String> known(String id, Product product) {
        var colours = new ArrayList<>(List.of(product.colour()));
        catalog.variants(id).forEach(v -> colours.add(v.colour()));
        return colours;
    }

    /** "brown" next to "Brown" would look like two colours, so the first spelling wins. */
    private static List<VariantEdit> spelledAlike(List<VariantEdit> edits, List<String> known) {
        var spellings = new ArrayList<>(known);
        return edits.stream().map(edit -> {
            if (edit.colour() == null) return edit;
            var same = spellings.stream().filter(edit.colour()::equalsIgnoreCase).findFirst().orElse(edit.colour());
            spellings.add(same);
            return edit.withColour(same);
        }).toList();
    }

    /**
     * Makes the stored variants match {@code edits}, keeping the row (and id) of each one that is still there.
     * Orders and shoppers' bags point at variant ids, so replacing the rows would break both.
     */
    private void saveVariants(String product, List<VariantEdit> edits, List<Variant> stored, String colour) {
        var rows = new ArrayList<Variant>();
        for (var edit : edits) {
            var row = stored.stream().filter(v -> edit.id() != null ? v.id().equals(edit.id()) : v.sku().equals(edit.sku()))
                    .findFirst().orElse(null);
            if (row == null && edit.id() != null) throw missing("Variant");
            if (row != null && rows.contains(row)) throw new BadRequestException("Invalid variants");
            rows.add(row);
        }
        for (var old : stored)
            if (!rows.contains(old)) deleteRows(() -> catalog.deleteVariant(product, old.id()));
        var stock = catalog.lockStock(product);
        int chosen = 0;
        for (int i = edits.size() - 1; i >= 0; i--) if (Boolean.TRUE.equals(edits.get(i).isDefault())) chosen = i;
        for (int i = 0; i < edits.size(); i++) {
            if (rows.get(i) == null) addVariantRow(product, edits.get(i), i == chosen, colour);
            else try { catalog.replaceVariant(rows.get(i).id(), product, keepSales(edits.get(i), stock.get(rows.get(i).id())), i == chosen); }
            catch (DuplicateKeyException ex) { throw skuTaken(); }
        }
    }

    /** Leaves stock alone unless the owner changed it, and asks again if it was sold in the meantime. */
    private static VariantEdit keepSales(VariantEdit edit, int now) {
        if (edit.expectedStock() == null || edit.expectedStock() == now || edit.stock() == null) return edit;
        if (edit.stock().equals(edit.expectedStock())) return edit.withStock(now);
        throw new ApiStatusException(HttpStatus.CONFLICT, "Stock for " + edit.label() + " changed to " + now
                + " while you were editing. Reload the page and enter the new stock again.");
    }

    /** Without a colour of its own it comes in the product's main one. */
    private String addVariantRow(String product, VariantEdit edit, boolean isDefault, String colour) {
        var id = id();
        try { catalog.insertVariant(id, product, edit.colour() == null ? edit.withColour(colour) : edit, isDefault); }
        catch (DuplicateKeyException ex) { throw skuTaken(); }
        return id;
    }

    private void verifyStoredVariants(String product, String status) {
        verifyVariants(status, catalog.variants(product).stream().map(Variant::priceKobo).toList());
    }

    private static ApiStatusException skuTaken() { return new ApiStatusException(HttpStatus.CONFLICT, "SKU already in use"); }

    private static int deleteRows(IntSupplier delete) {
        try { return delete.getAsInt(); }
        catch (DataIntegrityViolationException e) { throw new ApiStatusException(HttpStatus.CONFLICT, "The product or variant is referenced by an order"); }
    }

    private static boolean empty(ProductEdit edit) {
        return edit.slug() == null && edit.name() == null && edit.colour() == null && edit.description() == null
                && edit.careGuide() == null && edit.deliveryInfo() == null && edit.texture() == null && edit.laceType() == null
                && edit.isNewSeason() == null && !edit.featuredSortOrderPresent();
    }

    private static void verifyVariants(String status, List<Integer> prices) {
        if ("published".equals(status) && prices.isEmpty())
            throw new BadRequestException("Published products need at least one variant with price and stock");
        for (var price : prices)
            if ("published".equals(status) && price <= 0) throw new BadRequestException("Published variants need a price above zero");
    }

    private static String id() { return UUID.randomUUID().toString(); }
    private static NotFoundException missing(String resource) { return new NotFoundException(resource + " not found"); }
    private static BadRequestException empty() { return new BadRequestException("At least one field required"); }
}
