package com.geezee.api.catalog.web;

import java.util.List;
import com.geezee.api.catalog.domain.CatalogRows.Filters;
import com.geezee.api.catalog.service.CatalogService;
import com.geezee.api.catalog.web.CatalogResponses.*;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CatalogController {

    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/home")
    public Home home() {
        return catalog.getHome();
    }

    @GetMapping("/collections")
    public List<CollectionView> collections() {
        return catalog.listCollections();
    }

    @GetMapping("/products")
    public List<ProductCard> products(
            @RequestParam(required = false) String texture,
            @RequestParam(required = false) String colour,
            @RequestParam(required = false) String lace,
            @RequestParam(required = false) String collection,
            @RequestParam(required = false, defaultValue = "newest") String sort,
            @RequestParam(required = false) String availability,
            @RequestParam(required = false) String length,
            @RequestParam(required = false) Integer minPriceKobo,
            @RequestParam(required = false) Integer maxPriceKobo,
            @RequestParam(required = false) List<String> ids) {
        return catalog.listProducts(
                new CatalogService.ProductListQuery(texture, colour, lace, collection, sort, availability, length, minPriceKobo, maxPriceKobo, ids));
    }

    /** What there is to choose from in the length and price filters. */
    @GetMapping("/catalog/filters")
    public Filters filters() {
        return catalog.filters();
    }

    @GetMapping("/products/{slug}")
    public ProductDetail product(@PathVariable String slug) {
        return catalog.getProductBySlug(slug);
    }
}
