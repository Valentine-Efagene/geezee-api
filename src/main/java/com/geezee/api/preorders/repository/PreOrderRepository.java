package com.geezee.api.preorders.repository;

import com.geezee.api.orders.domain.OrderRows.Restock;
import com.geezee.api.persistence.JdbcSupport;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/** Slots: pre-ordered pieces whose first payment is in and which are still waiting for stock. */
@Repository
public class PreOrderRepository {
    /** Of order o and item i. Someone who is leaving, or has their money back, is not waiting any more. */
    private static final String WAITING = """
            i.allocated_at is null and o.plan_kind='preorder' and o.status in ('part_paid','paid')
              and not exists(select 1 from order_cancellations c where c.order_id=o.id and c.status in ('requested','approved'))
              and o.total_kobo>(select coalesce(sum(r.product_refund_kobo+r.shipping_refund_kobo),0) from order_refunds r
                where r.order_id=o.id and r.status='processed')
            """;
    /** When the slot was secured. */
    private static final String SECURED = "(select min(p.paid_at) from order_payments p where p.order_id=o.id)";
    private final JdbcSupport jdbc;

    public PreOrderRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    /** Holds the option until the transaction ends. Null when there is no such option. */
    public Integer lockStock(String variant) {
        return jdbc.scalar("select stock from product_variants where id=? for update", Integer.class, variant);
    }

    /** Gives one piece to whoever has waited longest. False when nobody is waiting. */
    public boolean giveNext(String variant) {
        return jdbc.update("""
                update order_items set allocated_at=now(),tell_arrived=true where id=(
                  select i.id from order_items i join orders o on o.id=i.order_id where i.variant_id=? and
                """ + WAITING + " order by " + SECURED + ",o.created_at,i.id limit 1)", variant) == 1;
    }

    public void changeStock(String variant, int by) {
        jdbc.update("update product_variants set stock=stock+?,updated_at=now() where id=?", by, variant);
    }

    public List<String> variants(String orderId) {
        return jdbc.rows("select distinct variant_id from order_items where order_id=? order by variant_id", (r, n) -> r.getString("variant_id"), orderId);
    }

    /** Pieces set aside for the order. */
    public List<Restock> allocated(String orderId) {
        return jdbc.rows("""
                select variant_id,sum(quantity)::int quantity from order_items where order_id=? and allocated_at is not null
                group by variant_id order by variant_id
                """, (r, n) -> new Restock(r.getString("variant_id"), r.getInt("quantity")), orderId);
    }

    /** A cancelled pre-order no longer holds a piece. */
    public void takeBack(String orderId) {
        jdbc.update("""
                update order_items i set allocated_at=null,tell_arrived=false from orders o
                where o.id=i.order_id and o.id=? and o.plan_kind='preorder'
                """, orderId);
    }

    public boolean waiting(String orderId) {
        return Boolean.TRUE.equals(jdbc.scalar("select exists(select 1 from order_items where order_id=? and allocated_at is null)", Boolean.class, orderId));
    }

    public Instant arrivedAt(String orderId) {
        return jdbc.one("select max(allocated_at) arrived from order_items where order_id=?", (r, n) -> JdbcSupport.instant(r, "arrived"), orderId);
    }

    /** Takes the customers to tell that their piece is here, so no other request tells them too. */
    public List<String> takeArrived(int limit) {
        return jdbc.rows("""
                update order_items set tell_arrived=false where id in (
                  select id from order_items where tell_arrived order by allocated_at limit ? for update skip locked)
                returning order_id
                """, (r, n) -> r.getString("order_id"), limit).stream().distinct().toList();
    }

    public record Wanted(String variantId, String productId, String productName, String productStatus, String variantLabel, String imageUrl,
            int slots, int fullyPaid, long paidKobo, long outstandingKobo, Instant oldest) {}

    /** What to buy in, longest-waiting first. */
    public List<Wanted> wanted() {
        return jdbc.rows("""
                select v.id variant_id,p.id product_id,p.name product_name,p.status product_status,vo.option_label,vo.image_url,count(*)::int slots,
                  count(*) filter (where o.status='paid')::int fully_paid,sum(paid.kobo)::bigint paid_kobo,sum(o.total_kobo-paid.kobo)::bigint outstanding_kobo,
                  min(paid.first) oldest
                from order_items i join orders o on o.id=i.order_id join product_variants v on v.id=i.variant_id
                  join products p on p.id=v.product_id join variant_options vo on vo.variant_id=v.id
                  cross join lateral (select coalesce(sum(op.amount_kobo),0) kobo,min(op.paid_at) first from order_payments op
                    where op.order_id=o.id and op.paid_at is not null) paid
                where
                """ + WAITING + " group by v.id,p.id,vo.option_label,vo.image_url order by min(paid.first)",
                (r, n) -> new Wanted(r.getString("variant_id"), r.getString("product_id"), r.getString("product_name"), r.getString("product_status"),
                        r.getString("option_label"), r.getString("image_url"), r.getInt("slots"), r.getInt("fully_paid"), r.getLong("paid_kobo"),
                        r.getLong("outstanding_kobo"), JdbcSupport.instant(r, "oldest")));
    }

    public int slots() {
        return jdbc.scalar("select count(*)::int from order_items i join orders o on o.id=i.order_id where " + WAITING, Integer.class);
    }

    public boolean takesPreOrders(String productId) {
        return Boolean.TRUE.equals(jdbc.scalar("select takes_preorders(?)", Boolean.class, productId));
    }
}
