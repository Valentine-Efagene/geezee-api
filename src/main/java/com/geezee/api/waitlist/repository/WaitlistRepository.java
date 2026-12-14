package com.geezee.api.waitlist.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.waitlist.domain.WaitlistEntry;
import com.geezee.api.waitlist.domain.WaitlistEntry.Member;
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


    public String findComingSoonProduct(String slug) {
        return jdbc.scalar("select id from products where slug=? and status='coming_soon'", String.class, slug);
    }

    public Member join(String id, String productId, String name, String email, String phone, String length) {
        return jdbc.one("""
                insert into product_waitlist(id,product_id,name,email,phone,preferred_length)
                values (?,?,?,?,?,?) on conflict do nothing returning id,email
                """, WaitlistRepository::member, id, productId, name, email, phone, length);
    }

    public Member findMember(String productId, String email) {
        return jdbc.one("select id,email from product_waitlist where product_id=? and lower(email)=?",
                WaitlistRepository::member, productId, email);
    }

    public List<WaitlistEntry> list(String id) {
        return jdbc.rows("select * from product_waitlist where product_id=? order by created_at", WaitlistRepository::entry, id);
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
        return jdbc.rows("select id from product_waitlist where product_id=? and notified_at is null order by created_at",
                (r, n) -> r.getString("id"), id);
    }

    public WaitlistEntry lockPending(String id) {
        return jdbc.one("select * from product_waitlist where id=? and notified_at is null for update", WaitlistRepository::entry, id);
    }

    public void markSent(String id) {
        jdbc.update("update product_waitlist set notified_at=now(),notify_status='sent',notify_error=null where id=?", id);
    }

    public void markFailed(String id) {
        jdbc.update("update product_waitlist set notify_status='failed',notify_error='Send failed' where id=?", id);
    }

    private static Member member(ResultSet r, int n) throws SQLException {
        return new Member(r.getString("id"), r.getString("email"));
    }

    private static WaitlistEntry entry(ResultSet r, int n) throws SQLException {
        return new WaitlistEntry(r.getString("id"), r.getString("product_id"), r.getString("name"), r.getString("email"),
                r.getString("phone"), r.getString("preferred_length"), JdbcSupport.instant(r, "created_at"),
                JdbcSupport.instant(r, "notified_at"), r.getString("notify_status"), r.getString("notify_error"));
    }
}
