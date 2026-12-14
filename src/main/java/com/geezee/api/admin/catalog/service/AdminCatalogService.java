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
    public AdminCatalogService(AdminCatalogRepository catalog) { this.catalog = catalog; }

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
        if (variants != null) {
            if (!create) deleteRows(() -> catalog.deleteVariants(productId));
            for (int i = 0; i < variants.size(); i++) addVariantRow(productId, variants.get(i), i == 0);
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
        product(product, true);
        addVariantRow(product, dto.edit(true), false);
        return get(product);
    }

    @Transactional
    public AdminProductResponse updateVariant(String product, String variant, VariantRequest dto) {
        product(product, true);
        var edit = dto.edit(false);
        if (edit.sku() == null && edit.label() == null && edit.length() == null && edit.density() == null
                && edit.priceKobo() == null && edit.stock() == null && edit.isDefault() == null) throw empty();
        try {
            if (catalog.updateVariant(variant, product, edit) < 1) throw missing("Variant");
        } catch (DuplicateKeyException ex) { throw new ApiStatusException(HttpStatus.CONFLICT, "SKU already in use"); }
        return get(product);
    }

    @Transactional
    public AdminProductResponse deleteVariant(String product, String variant) {
        product(product, true);
        if (deleteRows(() -> catalog.deleteVariant(product, variant)) < 1) throw missing("Variant");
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
        if (edit.alt() == null && edit.sortOrder() == null) throw empty();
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

    private void addVariantRow(String product, VariantEdit edit, boolean defaultValue) {
        try { catalog.insertVariant(id(), product, edit, defaultValue); }
        catch (DuplicateKeyException ex) { throw new ApiStatusException(HttpStatus.CONFLICT, "SKU already in use"); }
    }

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
        for (var price : prices) {
            if ("published".equals(status) && price <= 0) throw new BadRequestException("Published variants need a price above zero");
            if ("coming_soon".equals(status) && price > 0) throw new BadRequestException("Coming soon products should not have sale prices yet");
        }
    }

    private static String id() { return UUID.randomUUID().toString(); }
    private static NotFoundException missing(String resource) { return new NotFoundException(resource + " not found"); }
    private static BadRequestException empty() { return new BadRequestException("At least one field required"); }
}
