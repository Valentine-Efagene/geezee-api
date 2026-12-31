package com.geezee.api.waitlist.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.waitlist.domain.WaitlistEntry;
import com.geezee.api.waitlist.domain.WaitlistEntry.Alert;
import com.geezee.api.waitlist.domain.WaitlistEntry.Product;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

@Repository
public class WaitlistRepository {
    private final JdbcSupport jdbc;

    public WaitlistRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public List<WaitlistEntry> list(String id) {
        return jdbc.rows("select w.*,v.option_label variant_label from product_waitlist w left join variant_options v on v.variant_id=w.variant_id where w.product_id=? order by w.created_at", WaitlistRepository::entry, id);
    }

    public Product findPublishedProduct(String id) {
        return jdbc.one("select id,name,slug from products where id=? and status='published'",
                (r, n) -> new Product(r.getString("id"), r.getString("name"), r.getString("slug")), id);
    }

    public boolean hasStock(String id) {
        return jdbc.scalar("select id from product_variants where product_id=? and price_kobo>0 and stock>0 limit 1",
                String.class, id) != null;
    }

    public List<String> pending(String id) {
        return jdbc.rows("select id from product_waitlist where product_id=? and variant_id is null and notified_at is null order by created_at",
                (r, n) -> r.getString("id"), id);
    }

    public WaitlistEntry lockPending(String id) {
        return jdbc.one("select *,null variant_label from product_waitlist where id=? and notified_at is null for update", WaitlistRepository::entry, id);
    }

    public void markSent(String id) {
        jdbc.update("update product_waitlist set notified_at=now(),notify_status='sent',notify_error=null where id=?", id);
    }

    public void markFailed(String id) {
        jdbc.update("update product_waitlist set notify_status='failed',notify_error='Send failed' where id=?", id);
    }

    /** People whose option is back. {@code product} null means every product, leaving out emails that already failed. */
    public List<String> alertsDue(String product, int limit) {
        return jdbc.rows("""
                select w.id from product_waitlist w join product_variants v on v.id=w.variant_id join products p on p.id=w.product_id
                where w.notified_at is null and v.stock>0 and p.status='published'
                  and (w.product_id=? or cast(? as text) is null and w.notify_status is null)
                order by w.created_at limit ?
                """, (r, n) -> r.getString("id"), product, product, limit);
    }

    /** Null when another request is already sending it, or the option sold out again. */
    public Alert lockAlert(String id) {
        return jdbc.one("""
                select w.id,w.name,w.email,v.id variant_id,o.option_label label,p.name product_name,p.slug
                from product_waitlist w join product_variants v on v.id=w.variant_id join products p on p.id=w.product_id
                  join variant_options o on o.variant_id=v.id
                where w.id=? and w.notified_at is null and v.stock>0 for update of w skip locked
                """, (r, n) -> new Alert(r.getString("id"), r.getString("name"), r.getString("email"), r.getString("variant_id"),
                r.getString("label"), r.getString("product_name"), r.getString("slug")), id);
    }

    private static WaitlistEntry entry(ResultSet r, int n) throws SQLException {
        return new WaitlistEntry(r.getString("id"), r.getString("product_id"), r.getString("name"), r.getString("email"),
                r.getString("phone"), r.getString("preferred_length"), JdbcSupport.instant(r, "created_at"),
                JdbcSupport.instant(r, "notified_at"), r.getString("notify_status"), r.getString("notify_error"),
                r.getString("variant_id"), r.getString("variant_label"));
    }
}
