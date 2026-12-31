package com.geezee.api.admin.orders.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.admin.orders.domain.OrderRefund;
import com.geezee.api.admin.orders.domain.PaidOrder;
import com.geezee.api.ledger.repository.LedgerReportingRepository;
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
                  o.delivery_fee_kobo-coalesce(r.shipping,0) shipping_remaining_kobo,d.status delivery_status,
                  coalesce(r.kept,0) restocking_kept_kobo
                from orders o left join order_deliveries d on d.order_id=o.id left join lateral(select sum(product_refund_kobo) product,sum(shipping_refund_kobo) shipping,sum(%s) kept
                    from order_refunds r where order_id=o.id and status='processed') r on true
                where o.status='paid' order by o.paid_at desc,o.updated_at desc limit 200
                """.formatted(LedgerReportingRepository.RESTOCKING_KEPT), (r, n) -> new PaidOrder(r.getString("id"), r.getString("customer_name"),
                r.getString("customer_email"), r.getString("customer_phone"), r.getInt("subtotal_kobo"), r.getInt("delivery_fee_kobo"),
                r.getInt("total_kobo"), JdbcSupport.instant(r, "paid_at"), JdbcSupport.instant(r, "created_at"),
                r.getLong("product_refunded_kobo"), r.getLong("shipping_refunded_kobo"),
                r.getLong("product_remaining_kobo"), r.getLong("shipping_remaining_kobo"), r.getString("delivery_status"),
                r.getLong("restocking_kept_kobo")));
    }

    /** Orders still being paid for, the most overdue first. */
    public List<String> partPaid() {
        return jdbc.rows("""
                select o.id from orders o where o.status='part_paid'
                order by (select min(i.due_on) from order_installments i where i.order_id=o.id and i.paid_at is null),o.created_at limit 200
                """, (r, n) -> r.getString("id"));
    }

    public List<OrderRefund> refunds(String id) {
        return jdbc.rows("""
                select r.id,r.product_refund_kobo,r.shipping_refund_kobo,r.withheld_product_kobo,r.net_refund_kobo,r.method::text,r.status::text,
                  r.paystack_refund_id,r.note,r.created_at,j.posted_at processed_at,%s restocking_kept_kobo
                from order_refunds r join orders o on o.id=r.order_id left join journal_entries j on j.id=r.journal_entry_id
                where r.order_id=? order by r.created_at desc
                """.formatted(LedgerReportingRepository.RESTOCKING_KEPT), (r, n) -> new OrderRefund(r.getString("id"), r.getInt("product_refund_kobo"),
                r.getInt("shipping_refund_kobo"), r.getInt("withheld_product_kobo"), r.getInt("net_refund_kobo"),
                r.getString("method"), r.getString("status"), r.getString("paystack_refund_id"), r.getString("note"),
                JdbcSupport.instant(r, "created_at"), JdbcSupport.instant(r, "processed_at"), r.getInt("restocking_kept_kobo")), id);
    }
}
