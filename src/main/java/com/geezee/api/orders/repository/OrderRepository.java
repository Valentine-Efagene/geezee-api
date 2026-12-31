package com.geezee.api.orders.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.orders.domain.OrderRows.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

@Repository
public class OrderRepository {
    private final JdbcSupport jdbc;

    public OrderRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public void lockCheckoutKey(String key) {
        jdbc.lock("select pg_advisory_xact_lock(hashtextextended(?, 1))", key);
    }

    public Order findByCheckoutKey(String key) {
        return jdbc.one("select * from orders where checkout_idempotency_key=? limit 1", OrderRepository::order, key);
    }

    /** With what it costs today on this plan. */
    public Variant findVariant(String id, String plan) {
        return jdbc.one("""
                select v.id,v.product_id,v.stock,variant_price_kobo(v.id,?) price_kobo,v.price_kobo list_price_kobo,o.option_label,o.colour,o.image_url,p.name product_name,p.status product_status
                from product_variants v join products p on p.id=v.product_id join variant_options o on o.variant_id=v.id where v.id=?
                """, (r, n) -> new Variant(r.getString("id"), r.getString("product_id"), r.getString("option_label"), r.getInt("stock"),
                r.getInt("price_kobo"), r.getString("product_name"), r.getString("product_status"),
                r.getString("colour"), r.getString("image_url"), r.getInt("list_price_kobo")), plan, id);
    }

    public Order insert(NewOrder order) {
        return jdbc.one("""
                insert into orders(id,user_id,paystack_reference,customer_name,customer_phone,customer_email,pickup,delivery_location_id,
                    subtotal_kobo,delivery_fee_kobo,total_kobo,payment_access_token,checkout_idempotency_key,
                    payment_plan_id,plan_name,plan_kind,plan_grace_days,plan_fee_bps)
                values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) returning *
                """, OrderRepository::order, order.id(), order.userId(), order.reference(), order.customerName(),
                order.customerPhone(), order.customerEmail(), order.pickup(), order.locationId(), order.subtotalKobo(),
                order.deliveryFeeKobo(), order.totalKobo(), order.paymentAccessToken(), order.idempotencyKey(),
                order.plan().id(), order.plan().name(), order.plan().kind(), order.plan().graceDays(), order.plan().feeBps());
    }

    public boolean reserveStock(String id, int quantity) {
        return jdbc.update("update product_variants set stock=stock-?,updated_at=now() where id=? and stock>=?",
                quantity, id, quantity) == 1;
    }

    /** {@code waiting} is a pre-ordered piece the shop does not have yet. */
    public void insertItem(String id, String orderId, Variant variant, int quantity, boolean waiting) {
        jdbc.update("""
                insert into order_items(id,order_id,variant_id,product_name,variant_label,unit_price_kobo,quantity,colour,image_url,list_price_kobo,allocated_at)
                values (?,?,?,?,?,?,?,?,?,?,case when ? then null else now() end)
                """, id, orderId, variant.id(), variant.productName(), variant.label(), variant.priceKobo(), quantity,
                variant.colour(), variant.imageUrl(), variant.priceKobo() < variant.listPriceKobo() ? variant.listPriceKobo() : null, waiting);
    }

    public List<Order> findByUser(String id) {
        return jdbc.rows("select * from orders where user_id=? order by created_at desc", OrderRepository::order, id);
    }

    public Order find(String id) {
        return jdbc.one("select * from orders where id=?", OrderRepository::order, id);
    }

    /** Holds the order until the transaction ends. */
    public Order lock(String id) {
        return jdbc.one("select * from orders where id=? for update", OrderRepository::order, id);
    }

    /** Order numbers are the start of the id. They are short, so check who is asking before showing one. */
    public List<Order> findByNumber(String number) {
        return jdbc.rows("select * from orders where starts_with(id,lower(?))", OrderRepository::order, number);
    }

    /**
     * Finds an order by id or by any payment reference it has had: retries only add a suffix, as in GZ-AB12-2.
     * Only a whole reference may match, because knowing it is what lets a guest see the order.
     */
    public Order resolve(String reference, boolean lock) {
        String end = lock ? " for update" : "";
        var exact = jdbc.one("""
                select * from orders where paystack_reference=? or id=?
                order by (paystack_reference is null or paystack_reference<>?) limit 1
                """ + end, OrderRepository::order, reference, reference, reference);
        if (exact != null || !reference.matches("GZ-[0-9A-F]+(-\\d+)?")) return exact;
        String base = "GZ-" + reference.split("-")[1];
        return jdbc.one("select * from orders where paystack_reference=? or starts_with(paystack_reference,?) limit 1" + end,
                OrderRepository::order, base, base + "-");
    }

    public boolean replaceReference(String id, String old, String reference) {
        return jdbc.update("""
                update orders set paystack_reference=?,updated_at=now()
                where id=? and status in ('placed','part_paid') and coalesce(paystack_reference,'')=?
                """, reference, id, old == null ? "" : old) == 1;
    }

    /** Corrects who and where an unpaid order is for. Returns null when it is no longer unpaid. */
    public Order updateContact(String id, String userId, String name, String phone, String email, String location) {
        return jdbc.one("""
                update orders set user_id=?,customer_name=?,customer_phone=?,customer_email=?,delivery_location_id=?,updated_at=now()
                where id=? and status='placed' returning *
                """, OrderRepository::order, userId, name, phone, email, location, id);
    }

    public void markPaid(String id, String transaction) {
        jdbc.update("update orders set status='paid',paystack_transaction_id=?,paid_at=now(),updated_at=now() where id=?",
                transaction, id);
        reopenShopCancellation(id);
    }

    public void markPartPaid(String id) {
        jdbc.update("update orders set status='part_paid',updated_at=now() where id=?", id);
        reopenShopCancellation(id);
    }

    /** A payment that arrives after the shop cancelled the order waits for the shop to send it back. */
    private void reopenShopCancellation(String id) {
        jdbc.update("update order_cancellations set status='requested',decided_at=null where order_id=? and status='approved' and shop_reason is not null", id);
    }

    /** Null takes it off again, when the cancellation did not go ahead. */
    public void setCancellationFee(String id, Integer fee) {
        jdbc.update("update orders set cancellation_fee_kobo=? where id=?", fee, id);
    }

    public void cancel(String id) {
        jdbc.update("update orders set status='cancelled',updated_at=now() where id=?", id);
    }

    /** Counted from the last change, so someone still trying to pay keeps their pieces. */
    public List<String> unpaidFor(int minutes) {
        return jdbc.rows("select id from orders where status='placed' and updated_at<now()-make_interval(mins=>?) order by created_at limit 50",
                (r, n) -> r.getString("id"), minutes);
    }

    public boolean cancelUnpaidFor(String id, int minutes) {
        return jdbc.update("update orders set status='cancelled',updated_at=now() where id=? and status='placed' and updated_at<now()-make_interval(mins=>?)",
                id, minutes) == 1;
    }

    /** Someone is trying to pay, so their pieces are held for longer. */
    public void keepHolding(String id) {
        jdbc.update("update orders set updated_at=now() where id=? and status='placed'", id);
    }

    /** Lets the same bag be ordered again. */
    public void releaseCheckoutKey(String id) {
        jdbc.update("update orders set checkout_idempotency_key=null,updated_at=now() where id=?", id);
    }

    public List<Restock> quantities(String id) {
        return jdbc.rows("""
                select variant_id,sum(quantity)::int quantity from order_items where order_id=? group by variant_id order by variant_id
                """, (r, n) -> new Restock(r.getString("variant_id"), r.getInt("quantity")), id);
    }

    public List<Item> items(String id) {
        return jdbc.rows("select product_name,variant_label,quantity,unit_price_kobo,colour,image_url,list_price_kobo from order_items where order_id=?",
                (r, n) -> new Item(r.getString("product_name"), r.getString("variant_label"), r.getInt("quantity"),
                        r.getInt("unit_price_kobo"), r.getString("colour"), r.getString("image_url"), r.getObject("list_price_kobo", Integer.class)), id);
    }

    private static Order order(ResultSet r, int n) throws SQLException {
        return new Order(r.getString("id"), r.getString("user_id"), r.getString("status"), r.getString("customer_name"),
                r.getString("customer_phone"), r.getString("customer_email"), r.getBoolean("pickup"), r.getString("delivery_location_id"),
                r.getInt("subtotal_kobo"), r.getInt("delivery_fee_kobo"), r.getInt("total_kobo"),
                r.getString("payment_access_token"), r.getString("paystack_reference"), r.getString("paystack_transaction_id"),
                JdbcSupport.instant(r, "created_at"), JdbcSupport.instant(r, "paid_at"), JdbcSupport.instant(r, "updated_at"),
                new PlanTerms(r.getString("payment_plan_id"), r.getString("plan_name"), r.getString("plan_kind"), r.getInt("plan_grace_days"),
                        r.getInt("plan_fee_bps"), r.getObject("cancellation_fee_kobo", Integer.class)));
    }
}
