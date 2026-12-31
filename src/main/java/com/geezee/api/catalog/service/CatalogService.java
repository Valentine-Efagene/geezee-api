package com.geezee.api.catalog.service;

import com.geezee.api.catalog.domain.CatalogRows.*;
import com.geezee.api.catalog.repository.CatalogRepository;
import com.geezee.api.catalog.web.CatalogResponses;
import com.geezee.api.catalog.web.CatalogResponses.*;
import com.geezee.api.orders.service.UnpaidOrders;
import com.geezee.api.web.NotFoundException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

@Service
public class CatalogService {
    private static final String HERO_IMAGE =
            "https://images.unsplash.com/photo-1522337360788-8b13dee7a37e?auto=format&fit=crop&w=1600&q=80";
    private final CatalogRepository catalog;
    private final UnpaidOrders unpaid;
    public CatalogService(CatalogRepository catalog, UnpaidOrders unpaid) { this.catalog = catalog; this.unpaid = unpaid; }

    public record ProductListQuery(String texture, String colour, String laceType, String collection, String sort, String availability,
            String length, Integer minPriceKobo, Integer maxPriceKobo, List<String> ids) {}

    public Home getHome() {
        unpaid.releaseWhileBrowsing();
        var featured = catalog.featured();
        var newSeason = catalog.newSeason();
        return new Home("Made for the slay", HERO_IMAGE, attachListMeta(featured), attachListMeta(newSeason),
                List.of(new Trust("Quality you can see", "Premium lace and hair, checked before every order ships."),
                        new Trust("Delivery across Nigeria", "Clear fees at checkout. We ship to your door or pickup in Lagos."),
                        new Trust("Easy returns", "Unopened units within 7 days. See our returns policy for details.")));
    }

    public List<CollectionView> listCollections() { return catalog.collections().stream().map(CollectionView::from).toList(); }

    public List<ProductCard> listProducts(ProductListQuery query) {
        unpaid.releaseWhileBrowsing();
        var collection = filter(query.collection());
        var ids = collection == null ? null : catalog.productIdsForCollection(collection);
        if (query.ids() != null) ids = ids == null ? query.ids() : ids.stream().filter(query.ids()::contains).toList();
        if (ids != null && ids.isEmpty()) return List.of();
        var items = attachListMeta(catalog.products(new ProductFilter(filter(query.texture()), filter(query.colour()),
                filter(query.laceType()), ids, query.availability(),
                filter(query.length()), query.minPriceKobo(), query.maxPriceKobo())), filter(query.colour()));
        // Pieces without a price yet (coming soon) go last in both directions.
        var unpricedLast = Comparator.comparing((ProductCard card) -> card.priceKobo() == 0);
        if ("price_asc".equals(query.sort())) items.sort(unpricedLast.thenComparing(ProductCard::priceKobo));
        else if ("price_desc".equals(query.sort()))
            items.sort(unpricedLast.thenComparing(ProductCard::priceKobo, Comparator.reverseOrder()));
        return items;
    }

    public Filters filters() { return catalog.filters(); }

    /** The same cards the shop shows, in the order of {@code ids}. Pieces taken off sale are left out. */
    public List<ProductCard> cards(List<String> ids) {
        if (ids.isEmpty()) return List.of();
        var cards = attachListMeta(catalog.products(new ProductFilter(null, null, null, ids, null, null, null, null)));
        cards.sort(Comparator.comparingInt(card -> ids.indexOf(card.id())));
        return cards;
    }

    private static String filter(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    public ProductDetail getProductBySlug(String slug) {
        unpaid.releaseWhileBrowsing();
        var p = catalog.find(slug);
        if (p == null) throw new NotFoundException("Product not found");
        var variants = catalog.variants(p.id());
        return new ProductDetail(p.id(), p.slug(), p.name(), p.description(), p.careGuide(), p.deliveryInfo(), p.texture(),
                p.colour(), p.laceType(), p.isNewSeason(), p.status(), "coming_soon".equals(p.status()),
                catalog.media(p.id()).stream().map(MediaView::from).toList(),
                variants.stream().map(v -> VariantView.shown(v, p)).toList(), catalog.collectionSlugs(p.id()),
                colours(p.colour(), variants.stream().map(Variant::colour).toList()), p.takesPreOrders());
    }

    /** The main colour first, unless no option comes in it. */
    private static List<String> colours(String main, List<String> options) {
        if (options.isEmpty()) return List.of(main);
        return Stream.concat(Stream.of(main).filter(options::contains), options.stream()).distinct().toList();
    }

    private List<ProductCard> attachListMeta(List<Product> products) { return attachListMeta(products, null); }

    /** With a {@code colour}, each card shows a photo in it when there is one. */
    private List<ProductCard> attachListMeta(List<Product> products, String colour) {
        if (products.isEmpty()) return new ArrayList<>();
        var ids = products.stream().map(Product::id).toList();
        var media = new HashMap<String, String>();
        var photos = catalog.listMedia(ids).stream().filter(row -> "image".equals(row.kind())).toList();
        if (colour != null) for (var row : photos) if (colour.equals(row.colour())) media.putIfAbsent(row.productId(), row.url());
        for (var row : photos) media.putIfAbsent(row.productId(), row.url());
        var variants = catalog.listVariants(ids).stream().collect(Collectors.groupingBy(ListVariant::productId));
        var slugs = catalog.listCollectionLinks(ids).stream().collect(Collectors.groupingBy(CollectionLink::productId,
                Collectors.mapping(CollectionLink::slug, Collectors.toList())));
        var items = new ArrayList<ProductCard>();
        for (var p : products) {
            boolean comingSoon = "coming_soon".equals(p.status());
            var productVariants = variants.getOrDefault(p.id(), List.of());
            var sellable = productVariants.stream().filter(v -> v.priceKobo() > 0).toList();
            boolean hidden = comingSoon && !p.takesPreOrders();
            var cheapest = hidden ? null : sellable.stream().min(Comparator.comparing(ListVariant::priceKobo)).orElse(null);
            int min = cheapest == null ? 0 : cheapest.priceKobo();
            int max = hidden ? 0 : sellable.stream().map(ListVariant::priceKobo).max(Integer::compare).orElse(0);
            boolean inStock = !comingSoon && productVariants.stream().anyMatch(variant -> variant.stock() > 0);
            items.add(new ProductCard(p.id(), p.slug(), p.name(), p.texture(), p.colour(), p.laceType(), p.isNewSeason(),
                    p.status(), comingSoon, media.get(p.id()), min, max, slugs.getOrDefault(p.id(), List.of()), inStock,
                    colours(p.colour(), productVariants.stream().map(ListVariant::colour).toList()), p.takesPreOrders(),
                    cheapest == null ? null : CatalogResponses.was(cheapest.priceKobo(), cheapest.listPriceKobo())));
        }
        return items;
    }
}
