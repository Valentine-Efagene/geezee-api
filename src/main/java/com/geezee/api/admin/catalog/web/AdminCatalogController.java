package com.geezee.api.admin.catalog.web;

import com.geezee.api.admin.catalog.service.AdminCatalogService;
import com.geezee.api.admin.catalog.web.AdminCatalogRequests.*;
import com.geezee.api.admin.catalog.web.AdminCatalogResponses.*;
import com.geezee.api.orders.service.ArrivalEmails;
import com.geezee.api.waitlist.service.StockAlerts;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin")
class AdminCatalogController {

    private final AdminCatalogService catalog;

    private final StockAlerts alerts;

    private final ArrivalEmails arrivals;

    AdminCatalogController(AdminCatalogService catalog, StockAlerts alerts, ArrivalEmails arrivals) {
        this.catalog = catalog;
        this.alerts = alerts;
        this.arrivals = arrivals;
    }

    /** After the save, so nobody is told about stock that was not kept. */
    private AdminProductResponse tellWaiting(AdminProductResponse saved) {
        arrivals.sendAfterStocking();
        alerts.sendFor(saved.id());
        return saved;
    }

    @GetMapping("/products")
    List<ProductListItem> products() {
        return catalog.list();
    }

    @GetMapping("/products/{id}")
    AdminProductResponse product(@PathVariable String id) {
        return catalog.get(id);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    AdminProductResponse create(@Valid @RequestBody ProductRequest body) {
        return catalog.save(null, body);
    }

    @PatchMapping("/products/{id}")
    AdminProductResponse update(@PathVariable String id, @Valid @RequestBody ProductRequest body) {
        return tellWaiting(catalog.save(id, body));
    }

    @DeleteMapping("/products/{id}")
    void delete(@PathVariable String id) {
        catalog.delete(id);
    }

    @PostMapping("/products/{id}/variants")
    @ResponseStatus(HttpStatus.CREATED)
    AdminProductResponse addVariant(@PathVariable String id, @Valid @RequestBody VariantRequest body) {
        return catalog.addVariant(id, body);
    }

    @PatchMapping("/products/{id}/variants/{variantId}")
    AdminProductResponse updateVariant(
            @PathVariable String id,
            @PathVariable String variantId,
            @Valid @RequestBody VariantRequest body) {
        return tellWaiting(catalog.updateVariant(id, variantId, body));
    }

    @DeleteMapping("/products/{id}/variants/{variantId}")
    AdminProductResponse deleteVariant(@PathVariable String id, @PathVariable String variantId) {
        return catalog.deleteVariant(id, variantId);
    }

    @PostMapping("/products/{id}/media")
    @ResponseStatus(HttpStatus.CREATED)
    AdminProductResponse addMedia(@PathVariable String id, @Valid @RequestBody MediaCreate body) {
        return catalog.addMedia(id, body);
    }

    @PatchMapping("/products/{id}/media/{mediaId}")
    AdminProductResponse updateMedia(
            @PathVariable String id,
            @PathVariable String mediaId,
            @Valid @RequestBody MediaPatch body) {
        return catalog.updateMedia(id, mediaId, body);
    }

    @DeleteMapping("/products/{id}/media/{mediaId}")
    AdminProductResponse deleteMedia(@PathVariable String id, @PathVariable String mediaId) {
        return catalog.deleteMedia(id, mediaId);
    }

    @PutMapping("/products/{id}/media/order")
    AdminProductResponse reorder(@PathVariable String id, @Valid @RequestBody Reorder body) {
        return catalog.reorder(id, body);
    }

    @GetMapping("/collections")
    List<CollectionListItem> collections() {
        return catalog.collections();
    }

    @PostMapping("/products/{id}/collections")
    @ResponseStatus(HttpStatus.CREATED)
    void setCollections(@PathVariable String id, @Valid @RequestBody Collections body) {
        catalog.collections(id, body);
    }
}