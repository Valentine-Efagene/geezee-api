package com.geezee.api.admin.orders.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.admin.orders.domain.OrderRefund;
import com.geezee.api.admin.orders.domain.PaidOrder;
import java.util.List;

@Repository
public class AdminOrdersRepository {
    private final JdbcSupport jdbc;

    public AdminOrdersRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public List<PaidOrder> paid() {
        return jdbc.rows("""
                select o.id,o.customer_name,o.customer_email,o.customer_phone,o.subtotal_kobo,o.delivery_fee_kobo,o.total_kobo,
                  coalesce(o.paid_at,o.updated_at) paid_at,o.created_at,
                  coalesce(r.product,0) product_refunded_kobo,coalesce(r.shipping,0) shipping_refunded_kobo,
                  o.subtotal_kobo-coalesce(r.product,0) product_remaining_kobo,
                  o.delivery_fee_kobo-coalesce(r.shipping,0) shipping_remaining_kobo,d.status delivery_status
                from orders o left join order_deliveries d on d.order_id=o.id left join lateral(select sum(product_refund_kobo) product,sum(shipping_refund_kobo) shipping
                    from order_refunds where order_id=o.id and status='processed') r on true
                where o.status='paid' order by o.paid_at desc,o.updated_at desc limit 200
                """, (r, n) -> new PaidOrder(r.getString("id"), r.getString("customer_name"),
                r.getString("customer_email"), r.getString("customer_phone"), r.getInt("subtotal_kobo"), r.getInt("delivery_fee_kobo"),
                r.getInt("total_kobo"), JdbcSupport.instant(r, "paid_at"), JdbcSupport.instant(r, "created_at"),
                r.getLong("product_refunded_kobo"), r.getLong("shipping_refunded_kobo"),
                r.getLong("product_remaining_kobo"), r.getLong("shipping_remaining_kobo"), r.getString("delivery_status")));
    }

    public List<OrderRefund> refunds(String id) {
        return jdbc.rows("""
                select id,product_refund_kobo,shipping_refund_kobo,withheld_product_kobo,net_refund_kobo,method::text,status::text,
                  paystack_refund_id,note,created_at
                from order_refunds where order_id=? order by created_at desc
                """, (r, n) -> new OrderRefund(r.getString("id"), r.getInt("product_refund_kobo"),
                r.getInt("shipping_refund_kobo"), r.getInt("withheld_product_kobo"), r.getInt("net_refund_kobo"),
                r.getString("method"), r.getString("status"), r.getString("paystack_refund_id"), r.getString("note"),
                JdbcSupport.instant(r, "created_at")), id);
    }
}
