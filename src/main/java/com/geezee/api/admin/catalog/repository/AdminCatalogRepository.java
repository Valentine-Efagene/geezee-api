package com.geezee.api.admin.catalog.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.admin.catalog.domain.AdminCatalogChanges.*;
import com.geezee.api.admin.catalog.domain.AdminCatalogRows.*;
import com.geezee.api.catalog.domain.CatalogRows.Media;
import com.geezee.api.catalog.domain.CatalogRows.Variant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.RowMapper;

@Repository
public class AdminCatalogRepository {
    private final JdbcSupport jdbc;

    public AdminCatalogRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Product> PRODUCT = (r, n) -> new Product(r.getString("id"), r.getString("slug"), r.getString("name"),
            r.getString("description"), r.getString("care_guide"), r.getString("delivery_info"), r.getString("texture"),
            r.getString("colour"), r.getString("lace_type"), r.getBoolean("is_new_season"), r.getBoolean("is_published"),
            r.getString("status"), r.getObject("featured_sort_order", Integer.class));

    public List<ProductSummary> products() {
        return jdbc.rows("""
                select p.id,p.slug,p.name,p.texture,p.colour,p.lace_type,p.is_new_season,p.is_published,p.status,
                  (select url from product_media m where m.product_id=p.id and m.kind='image' order by sort_order limit 1) image_url,
                  (select coalesce(min(price_kobo),0) from product_variants v where v.product_id=p.id) price_kobo,
                  (select coalesce(sum(stock),0) from product_variants v where v.product_id=p.id) stock_total,
                  (select count(*) from product_waitlist w where w.product_id=p.id) waitlist_count
                from products p order by p.created_at desc
                """, (r, n) -> new ProductSummary(r.getString("id"), r.getString("slug"), r.getString("name"),
                r.getString("texture"), r.getString("colour"), r.getString("lace_type"), r.getBoolean("is_new_season"),
                r.getBoolean("is_published"), r.getString("status"), r.getString("image_url"), r.getInt("price_kobo"),
                r.getLong("stock_total"), r.getLong("waitlist_count")));
    }

    public Product find(String id, boolean lock) {
        return jdbc.one("select * from products where id=?" + (lock ? " for update" : ""), PRODUCT, id);
    }

    public List<Variant> variants(String id) {
        return jdbc.rows("""
                select id,sku,label,length,density,price_kobo,stock,is_default,o.colour option_colour,o.option_label
                from product_variants v join variant_options o on o.variant_id=v.id
                where product_id=? order by is_default desc,price_kobo asc
                """, (r, n) -> new Variant(r.getString("id"), r.getString("sku"), r.getString("label"),
                r.getString("length"), r.getString("density"), r.getInt("price_kobo"), r.getInt("stock"), r.getBoolean("is_default"), r.getString("option_colour"), r.getString("option_label"), r.getInt("price_kobo")), id);
    }

    public List<Media> media(String id) {
        return jdbc.rows("select id,url,alt,kind,colour from product_media where product_id=? order by sort_order",
                (r, n) -> new Media(r.getString("id"), r.getString("url"), r.getString("alt"), r.getString("kind"), r.getString("colour")), id);
    }

    public long waitlistCount(String id) {
        return jdbc.scalar("select count(*) count from product_waitlist where product_id=?", Long.class, id);
    }

    public List<String> slugs(String id) {
        return jdbc.rows("select c.slug from product_collections l join collections c on c.id=l.collection_id where l.product_id=?",
                (r, n) -> r.getString("slug"), id);
    }

    public List<Collection> collections() {
        return jdbc.rows("select id,slug,name,sort_order from collections order by sort_order",
                (r, n) -> new Collection(r.getString("id"), r.getString("slug"), r.getString("name"), r.getInt("sort_order")));
    }

    public String collectionId(String slug) { return jdbc.scalar("select id from collections where slug=?", String.class, slug); }

    public void deleteCollections(String id) { jdbc.update("delete from product_collections where product_id=?", id); }

    public void addCollection(String id, String collection) {
        jdbc.update("insert into product_collections(product_id,collection_id) values (?,?)", id, collection);
    }

    public int deleteProduct(String id) { return jdbc.update("delete from products where id=?", id); }

    public int deleteVariant(String product, String id) {
        return jdbc.update("delete from product_variants where id=? and product_id=?", id, product);
    }

    public int deleteMedia(String product, String id) {
        return jdbc.update("delete from product_media where id=? and product_id=?", id, product);
    }

    public int reorder(String product, String media, int order) {
        return jdbc.update("update product_media set sort_order=? where id=? and product_id=?", order, media, product);
    }

    public void insertProduct(String id, ProductEdit edit, String status, boolean published) {
        var fields = productFields(edit, status, published);
        fields.put("id", id);
        insert("products", fields);
    }

    public void updateProduct(String id, ProductEdit edit, String status, boolean published) {
        update("products", productFields(edit, status, published), "id=?", true, id);
    }

    public void insertVariant(String id, String product, VariantEdit edit, boolean defaultValue) {
        var fields = variantFields(edit);
        fields.put("id", id);
        fields.put("product_id", product);
        fields.put("is_default", defaultValue);
        insert("product_variants", fields);
    }

    public int updateVariant(String id, String product, VariantEdit edit) {
        return update("product_variants", variantFields(edit), "id=? and product_id=?", false, id, product);
    }

    /** Overwrites a row with a full edit, clearing optional text that was left out. Stock is kept when omitted. */
    public void replaceVariant(String id, String product, VariantEdit edit, boolean isDefault) {
        var fields = variantFields(edit);
        fields.put("length", edit.length());
        fields.put("density", edit.density());
        fields.put("is_default", isDefault);
        update("product_variants", fields, "id=? and product_id=?", true, id, product);
    }

    /** The main colour got a new name: what was in it follows. */
    public void renameColour(String product, String from, String to) {
        jdbc.update("update product_variants set colour=? where product_id=? and lower(colour)=lower(?)", to, product, from);
        jdbc.update("update product_media set colour=? where product_id=? and lower(colour)=lower(?)", to, product, from);
    }

    /** Photos of a colour the product no longer comes in are for every colour again. */
    public void releasePhotos(String product) {
        jdbc.update("""
                update product_media m set colour=null where m.product_id=? and m.colour is not null
                  and exists (select 1 from product_variants v where v.product_id=m.product_id)
                  and not exists (select 1 from variant_options o join product_variants v on v.id=o.variant_id
                    where v.product_id=m.product_id and o.colour=m.colour)
                """, product);
    }

    public void clearOtherDefaults(String product, String variant) {
        jdbc.update("update product_variants set is_default=false where product_id=? and id<>? and is_default", product, variant);
    }

    public void insertMedia(String id, String product, MediaEdit edit) {
        var fields = mediaFields(edit);
        fields.put("id", id);
        fields.put("product_id", product);
        fields.put("url", edit.url());
        fields.put("kind", edit.kind());
        insert("product_media", fields);
    }

    public int updateMedia(String id, String product, MediaEdit edit) {
        return update("product_media", mediaFields(edit), "id=? and product_id=?", false, id, product);
    }

    /** Stock by variant id. The rows stay locked, so a checkout cannot sell between this and the save. */
    public Map<String,Integer> lockStock(String product) {
        var stock = new LinkedHashMap<String,Integer>();
        jdbc.rows("select id,stock from product_variants where product_id=? order by id for update",
                (r, n) -> stock.put(r.getString("id"), r.getInt("stock")), product);
        return stock;
    }

    private static Fields productFields(ProductEdit edit, String status, boolean published) {
        var fields = new Fields();
        fields.add("slug", edit.slug());
        fields.add("name", edit.name());
        fields.add("colour", edit.colour());
        fields.add("description", edit.description());
        fields.add("care_guide", edit.careGuide());
        fields.add("delivery_info", edit.deliveryInfo());
        fields.add("texture", edit.texture());
        fields.add("lace_type", edit.laceType());
        fields.add("is_new_season", edit.isNewSeason());

        if (edit.featuredSortOrderPresent()) fields.put("featured_sort_order", edit.featuredSortOrder());
        if (status != null) {
            fields.put("status", status);
            fields.put("is_published", published);
        }
        return fields;
    }

    private static Fields variantFields(VariantEdit edit) {
        var fields = new Fields();
        fields.add("sku", edit.sku());
        fields.add("label", edit.label());
        fields.add("length", edit.length());
        fields.add("density", edit.density());
        fields.add("colour", edit.colour());
        fields.add("price_kobo", edit.priceKobo());
        fields.add("stock", edit.stock());
        fields.add("is_default", edit.isDefault());

        return fields;
    }

    private static Fields mediaFields(MediaEdit edit) {
        var fields = new Fields();
        fields.add("alt", edit.alt());
        fields.add("sort_order", edit.sortOrder());
        if (edit.colourPresent()) fields.put("colour", edit.colour());
        return fields;
    }

    private static class Fields extends LinkedHashMap<String,Object> {
        void add(String column, Object value) { if (value != null) put(column, value); }
    }

    private int update(String table, Fields fields, String where, boolean timestamp, Object... args) {
        var params = new ArrayList<>(fields.values());
        var assignments = new ArrayList<>(fields.keySet().stream().map(k -> k + "=" + placeholder(k)).toList());
        if (timestamp) assignments.add("updated_at=now()");
        params.addAll(List.of(args));
        return jdbc.update("update " + table + " set " + String.join(",", assignments) + " where " + where, params.toArray());
    }

    private void insert(String table, Fields fields) {
        jdbc.update("insert into " + table + "(" + String.join(",", fields.keySet()) + ") values ("
                + String.join(",", fields.keySet().stream().map(AdminCatalogRepository::placeholder).toList()) + ")",
                fields.values().toArray());
    }

    private static String placeholder(String field) {
        return switch (field) {
            case "texture" -> "cast(? as hair_texture)";
            case "lace_type" -> "cast(? as lace_type)";
            case "kind" -> "cast(? as media_kind)";
            case "status" -> "cast(? as product_status)";
            default -> "?";
        };
    }
}
