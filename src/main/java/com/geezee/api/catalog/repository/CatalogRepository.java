package com.geezee.api.catalog.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.catalog.domain.CatalogRows.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Repository
public class CatalogRepository {
    /** Lengths are typed by hand ("18", "18 inches"), or only in the option's name. Three digits or more is not a length. */
    private static final String INCHES = """
            coalesce(substring(v.length from '^[^0-9]*([1-9][0-9]?)([^0-9]|$)'), substring(v.label from '([1-9][0-9]?) *(["”″]|in)'))""";
    private final JdbcSupport jdbc;

    public CatalogRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public List<Product> featured() {
        return jdbc.rows("""
                SELECT *, takes_preorders(id) AS preorders FROM products
                WHERE status IN ('published', 'coming_soon') AND featured_sort_order IS NOT NULL
                ORDER BY featured_sort_order ASC
                LIMIT 6
                """, CatalogRepository::product);
    }

    public List<Product> newSeason() {
        return jdbc.rows("""
                SELECT *, takes_preorders(id) AS preorders FROM products
                WHERE status IN ('published', 'coming_soon') AND is_new_season = true
                ORDER BY created_at DESC
                LIMIT 8
                """, CatalogRepository::product);
    }

    public List<Collection> collections() {
        return jdbc.rows("""
                SELECT slug, name, description FROM collections
                ORDER BY sort_order ASC
                """, (r, n) -> new Collection(r.getString("slug"), r.getString("name"), r.getString("description")));
    }

    public List<Product> products(ProductFilter query) {
        var sql = new StringBuilder("SELECT *, takes_preorders(id) AS preorders FROM products WHERE 1=1");
        var args = new ArrayList<Object>();
        if ("coming_soon".equals(query.availability())) {
            sql.append(" AND status = 'coming_soon'");
        } else if ("published".equals(query.availability())) {
            sql.append(" AND status = 'published'");
        } else {
            sql.append(" AND status IN ('published', 'coming_soon')");
        }
        // Compare enum columns as text: an unknown filter value then matches nothing instead of failing.
        if (query.texture() != null) {
            sql.append(" AND texture::text = ?");
            args.add(query.texture());
        }
        if (query.laceType() != null) {
            sql.append(" AND lace_type::text = ?");
            args.add(query.laceType());
        }
        if (query.productIds() != null) {
            var ids = query.productIds();
            sql.append(" AND id IN (").append(inClause(ids)).append(")");
            args.addAll(ids);
        }
        // Shown to shoppers as "In stock", so sold-out pieces are left out.
        boolean inStock = "published".equals(query.availability());
        if (query.colour() != null && !inStock && query.length() == null && query.minPriceKobo() == null && query.maxPriceKobo() == null) {
            // A piece with no options yet, such as one coming soon, only has its main colour.
            sql.append(" AND (EXISTS (SELECT 1 FROM product_variants v WHERE v.product_id = products.id AND coalesce(v.colour, products.colour) = ?)")
                    .append(" OR colour = ? AND NOT EXISTS (SELECT 1 FROM product_variants v WHERE v.product_id = products.id))");
            args.add(query.colour());
            args.add(query.colour());
        } else if (query.colour() != null || inStock || query.length() != null || query.minPriceKobo() != null || query.maxPriceKobo() != null) {
            // One option has to match everything: an 18" within the budget, not an 18" and a cheaper 14".
            sql.append(" AND EXISTS (SELECT 1 FROM product_variants v WHERE v.product_id = products.id");
            if (inStock) sql.append(" AND v.stock > 0");
            if (query.colour() != null) {
                sql.append(" AND coalesce(v.colour, products.colour) = ?");
                args.add(query.colour());
            }
            if (query.length() != null) {
                sql.append(" AND ").append(INCHES).append(" = ?");
                args.add(query.length());
            }
            if (query.minPriceKobo() != null || query.maxPriceKobo() != null) {
                // The price of a piece coming soon is only shown when it can be pre-ordered.
                sql.append(" AND (products.status = 'published' OR takes_preorders(products.id))");
                sql.append(" AND v.price_kobo > 0 AND variant_shown_price_kobo(v.id) BETWEEN ? AND ?");
                args.add(query.minPriceKobo() == null ? 0 : query.minPriceKobo());
                args.add(query.maxPriceKobo() == null ? Integer.MAX_VALUE : query.maxPriceKobo());
            }
            sql.append(")");
        }
        sql.append(" ORDER BY created_at DESC");
        return jdbc.rows(sql.toString(), CatalogRepository::product, args.toArray());
    }

    public Filters filters() {
        var lengths = jdbc.rows("SELECT DISTINCT " + INCHES + "::int AS inches FROM product_variants v JOIN products p ON p.id = v.product_id"
                + " WHERE p.status IN ('published', 'coming_soon') AND " + INCHES + " IS NOT NULL ORDER BY 1", (r, n) -> r.getInt("inches"));
        return jdbc.one("""
                SELECT min(variant_shown_price_kobo(v.id)) AS low, max(variant_shown_price_kobo(v.id)) AS high FROM product_variants v JOIN products p ON p.id = v.product_id
                WHERE p.status = 'published' AND v.price_kobo > 0
                """, (r, n) -> new Filters(lengths, r.getObject("low", Integer.class), r.getObject("high", Integer.class)));
    }

    public Product find(String slug) {
        return jdbc.one("""
                SELECT *, takes_preorders(id) AS preorders FROM products
                WHERE slug = ? AND status IN ('published', 'coming_soon')
                LIMIT 1
                """, CatalogRepository::product, slug);
    }

    /** A colour none of the options come in counts as every colour. */
    public List<Media> media(String id) {
        return jdbc.rows("""
                SELECT id, url, alt, kind,
                  (SELECT m.colour WHERE EXISTS (SELECT 1 FROM variant_options o JOIN product_variants v ON v.id = o.variant_id
                    WHERE v.product_id = m.product_id AND o.colour = m.colour)) AS colour
                FROM product_media m
                WHERE product_id = ?
                ORDER BY sort_order ASC
                """, (r, n) -> new Media(r.getString("id"), r.getString("url"),
                r.getString("alt"), r.getString("kind"), r.getString("colour")), id);
    }

    public List<Variant> variants(String id) {
        return jdbc.rows("""
                SELECT id, sku, label, length, density, variant_shown_price_kobo(id) AS price_kobo, v.price_kobo AS list_price_kobo, stock, is_default, o.colour AS option_colour, o.option_label
                FROM product_variants v JOIN variant_options o ON o.variant_id = v.id
                WHERE product_id = ?
                ORDER BY is_default DESC, price_kobo ASC
                """, (r, n) -> new Variant(r.getString("id"), r.getString("sku"),
                r.getString("label"), r.getString("length"), r.getString("density"), r.getInt("price_kobo"),
                r.getInt("stock"), r.getBoolean("is_default"), r.getString("option_colour"), r.getString("option_label"),
                r.getInt("list_price_kobo")), id);
    }

    public List<String> collectionSlugs(String id) {
        return jdbc.rows("""
                SELECT c.slug FROM product_collections pc
                INNER JOIN collections c ON c.id = pc.collection_id
                WHERE pc.product_id = ?
                """, (r, n) -> r.getString("slug"), id);
    }

    public List<String> productIdsForCollection(String slug) {
        return jdbc.rows("""
                SELECT pc.product_id FROM product_collections pc
                INNER JOIN collections c ON c.id = pc.collection_id
                WHERE c.slug = ?
                """, (r, n) -> r.getString("product_id"), slug);
    }

    public List<ListMedia> listMedia(List<String> ids) {
        return jdbc.rows("SELECT product_id, url, kind, colour, sort_order FROM product_media WHERE product_id IN ("
                        + inClause(ids) + ") ORDER BY sort_order ASC",
                (r, n) -> new ListMedia(r.getString("product_id"), r.getString("url"), r.getString("kind"), r.getString("colour")), ids.toArray());
    }

    public List<ListVariant> listVariants(List<String> ids) {
        return jdbc.rows("SELECT product_id, variant_shown_price_kobo(id) AS price_kobo, v.price_kobo AS list_price_kobo, stock, o.colour FROM product_variants v JOIN variant_options o ON o.variant_id = v.id"
                        + " WHERE product_id IN (" + inClause(ids) + ") ORDER BY is_default DESC, price_kobo ASC",
                (r, n) -> new ListVariant(r.getString("product_id"), r.getInt("price_kobo"), r.getInt("stock"), r.getString("colour"),
                        r.getInt("list_price_kobo")), ids.toArray());
    }

    public List<CollectionLink> listCollectionLinks(List<String> ids) {
        return jdbc.rows("""
                SELECT pc.product_id, c.slug FROM product_collections pc
                INNER JOIN collections c ON c.id = pc.collection_id
                WHERE pc.product_id IN (""" + inClause(ids) + ")",
                (r, n) -> new CollectionLink(r.getString("product_id"), r.getString("slug")), ids.toArray());
    }

    private static String inClause(List<String> ids) {
        return ids.stream().map(id -> "?").collect(Collectors.joining(","));
    }

    private static Product product(ResultSet r, int n) throws SQLException {
        return new Product(r.getString("id"), r.getString("slug"), r.getString("name"), r.getString("description"),
                r.getString("care_guide"), r.getString("delivery_info"), r.getString("texture"), r.getString("colour"),
                r.getString("lace_type"), r.getBoolean("is_new_season"), r.getString("status"), r.getBoolean("preorders"));
    }
}
