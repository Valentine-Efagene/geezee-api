package com.geezee.api.sales.repository;

import com.geezee.api.persistence.JdbcSupport;
import com.geezee.api.sales.domain.Sale;
import com.geezee.api.sales.domain.Sale.Rule;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class SaleRepository {
    private final JdbcSupport jdbc;

    public SaleRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public LocalDate today() { return jdbc.scalar("select (now() at time zone 'Africa/Lagos')::date", LocalDate.class); }

    /** Latest first. */
    public List<Sale> all() { return jdbc.rows("select * from sales order by starts_on desc,created_at desc", (r, n) -> sale(r)); }

    public Sale find(String id) { return jdbc.one("select * from sales where id=?", (r, n) -> sale(r), id); }

    /** Holds the sale until the transaction ends. */
    public Sale lock(String id) { return jdbc.one("select * from sales where id=? for update", (r, n) -> sale(r), id); }

    /** Keeps the status of a sale that is already there. */
    public void save(Sale sale) {
        jdbc.update("""
                insert into sales(id,name,starts_on,ends_on) values (?,?,?,?)
                on conflict (id) do update set name=excluded.name,starts_on=excluded.starts_on,ends_on=excluded.ends_on,updated_at=now()
                """, sale.id(), sale.name(), sale.startsOn(), sale.endsOn());
        jdbc.update("delete from sale_rules where sale_id=?", sale.id());
        for (var rule : sale.rules())
            jdbc.update("insert into sale_rules(sale_id,product_id,variant_id,plan_id,percent_bps,amount_kobo) values (?,?,?,?,?,?)",
                    sale.id(), rule.productId(), rule.variantId(), rule.planId(), rule.percentBps(), rule.amountKobo());
    }

    public void setStatus(String id, String status) { jdbc.update("update sales set status=?,updated_at=now() where id=?", status, id); }

    public void delete(String id) { jdbc.update("delete from sales where id=?", id); }

    /** An active sale on any of these days, other than this one. */
    public Sale overlapping(Sale sale) {
        return jdbc.one("select * from sales where status='active' and id<>? and starts_on<=? and ends_on>=? limit 1", (r, n) -> sale(r),
                sale.id(), sale.endsOn(), sale.startsOn());
    }

    public record Option(String id, String productId, String label, int priceKobo) {}

    public record Product(String id, String name, String status, String imageUrl, List<Option> options) {}

    /** What can go in a sale, by name. Drafts are in it too, so a sale can be ready before they are. */
    public List<Product> products() {
        var options = jdbc.rows("""
                select v.id,v.product_id,o.option_label,v.price_kobo from product_variants v join variant_options o on o.variant_id=v.id
                where v.price_kobo>0 order by v.is_default desc,v.price_kobo,v.id
                """, (r, n) -> new Option(r.getString("id"), r.getString("product_id"), r.getString("option_label"), r.getInt("price_kobo")));
        return jdbc.rows("""
                select p.id,p.name,p.status,(select url from product_media m where m.product_id=p.id and m.kind='image' order by sort_order limit 1) image_url
                from products p order by lower(p.name),p.id
                """, (r, n) -> new Product(r.getString("id"), r.getString("name"), r.getString("status"), r.getString("image_url"), List.of()))
                .stream().map(p -> new Product(p.id(), p.name(), p.status(), p.imageUrl(),
                        options.stream().filter(o -> o.productId().equals(p.id())).toList()))
                .filter(p -> !p.options().isEmpty()).toList();
    }

    private Sale sale(ResultSet r) throws SQLException {
        String id = r.getString("id");
        return new Sale(id, r.getString("name"), r.getObject("starts_on", LocalDate.class), r.getObject("ends_on", LocalDate.class), r.getString("status"),
                jdbc.rows("select * from sale_rules where sale_id=? order by product_id,variant_id nulls first,plan_id nulls first", (s, n) -> new Rule(
                        s.getString("product_id"), s.getString("variant_id"), s.getString("plan_id"),
                        s.getObject("percent_bps", Integer.class), s.getObject("amount_kobo", Integer.class)), id));
    }
}
