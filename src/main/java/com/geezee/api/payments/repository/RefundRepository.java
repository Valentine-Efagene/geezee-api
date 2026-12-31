package com.geezee.api.payments.repository;

import com.geezee.api.persistence.JdbcSupport;
import com.geezee.api.payments.domain.RefundRecord;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class RefundRepository {
    private final JdbcSupport jdbc;

    public RefundRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public boolean hasOpenRefund(String orderId) {
        return Boolean.TRUE.equals(jdbc.scalar("""
                select exists(select 1 from order_refunds where order_id=? and status in ('pending','processing','needs_attention'))
                """, Boolean.class, orderId));
    }

    /** What has been given back so far. */
    public long processed(String orderId) {
        return jdbc.scalar("select coalesce(sum(product_refund_kobo+shipping_refund_kobo),0) from order_refunds where order_id=? and status='processed'",
                Long.class, orderId);
    }

    /** Given back, or on its way. */
    public long committed(String orderId) {
        return jdbc.scalar("select coalesce(sum(product_refund_kobo+shipping_refund_kobo),0) from order_refunds where order_id=? and status<>'failed'",
                Long.class, orderId);
    }

    /** Of one payment: given back, or on its way. */
    public long committedOf(String paymentId) {
        return jdbc.scalar("select coalesce(sum(net_refund_kobo),0) from order_refunds where payment_id=? and status<>'failed'", Long.class, paymentId);
    }

    public void insert(RefundRecord refund) {
        jdbc.update("""
                insert into order_refunds(id,order_id,product_refund_kobo,shipping_refund_kobo,withheld_product_kobo,
                  deduction_kind,deduction_value,journal_entry_id,recorded_by_user_id,note,method,status,net_refund_kobo,
                  paystack_refund_id,paystack_error,payment_id)
                values (?,?,?,?,?,cast(? as refund_deduction_kind),?,?,?,?,cast(? as refund_method),cast(? as refund_status),
                  ?,?,?,?)
                """, refund.id(), refund.orderId(), refund.productRefundKobo(), refund.shippingRefundKobo(),
                refund.withheldProductKobo(), refund.deductionKind(), refund.deductionValue(), refund.journalEntryId(),
                refund.actor(), refund.note(), refund.method(), refund.status(), refund.netRefundKobo(),
                refund.paystackRefundId(), refund.paystackError(), refund.paymentId());
    }

    public void updatePaystackId(String id, String paystackRefundId) {
        jdbc.update("update order_refunds set paystack_refund_id=? where id=?", paystackRefundId, id);
    }

    public void recordFailure(String id, String status, String message) {
        jdbc.update("update order_refunds set status=cast(? as refund_status), paystack_error=? where id=?", status, message, id);
    }

    public void updateStatus(String id, String status, String journalEntryId) {
        if (journalEntryId == null)
            jdbc.update("update order_refunds set status=cast(? as refund_status) where id=?", status, id);
        else
            jdbc.update("update order_refunds set status=cast(? as refund_status), journal_entry_id=? where id=?",
                    status, journalEntryId, id);
    }

    public Optional<RefundRecord> findByPaystackRefundId(String paystackRefundId) {
        return Optional.ofNullable(jdbc.one("""
                select id,order_id,product_refund_kobo,shipping_refund_kobo,withheld_product_kobo,deduction_kind::text,
                  deduction_value,journal_entry_id,recorded_by_user_id,note,method::text,status::text,net_refund_kobo,
                  paystack_refund_id,paystack_error,payment_id
                from order_refunds where paystack_refund_id=?
                """, this::row, paystackRefundId));
    }

    /** The open Paystack refunds we never got an answer about. An order paid in parts can have one for each payment. */
    public List<RefundRecord> findUnconfirmed(String orderId) {
        return jdbc.rows("""
                select id,order_id,product_refund_kobo,shipping_refund_kobo,withheld_product_kobo,deduction_kind::text,
                  deduction_value,journal_entry_id,recorded_by_user_id,note,method::text,status::text,net_refund_kobo,
                  paystack_refund_id,paystack_error,payment_id
                from order_refunds where order_id=? and method='paystack' and paystack_refund_id is null
                  and status in ('pending','processing','needs_attention')
                order by created_at desc
                """, this::row, orderId);
    }

    /** False while the request that created it could still be waiting for Paystack. */
    public boolean olderThan(String id, int minutes) {
        return Boolean.TRUE.equals(jdbc.scalar("select created_at<now()-make_interval(mins=>?) from order_refunds where id=?",
                Boolean.class, minutes, id));
    }

    public Optional<RefundRecord> findById(String id) {
        return Optional.ofNullable(jdbc.one("""
                select id,order_id,product_refund_kobo,shipping_refund_kobo,withheld_product_kobo,deduction_kind::text,
                  deduction_value,journal_entry_id,recorded_by_user_id,note,method::text,status::text,net_refund_kobo,
                  paystack_refund_id,paystack_error,payment_id
                from order_refunds where id=?
                """, this::row, id));
    }

    private RefundRecord row(java.sql.ResultSet r, int n) throws java.sql.SQLException {
        return new RefundRecord(r.getString("id"), r.getString("order_id"), r.getInt("product_refund_kobo"),
                r.getInt("shipping_refund_kobo"), r.getInt("withheld_product_kobo"), r.getString("deduction_kind"),
                r.getObject("deduction_value") == null ? null : Long.valueOf(r.getLong("deduction_value")), r.getString("journal_entry_id"), r.getString("recorded_by_user_id"),
                r.getString("note"), r.getString("method"), r.getString("status"), r.getInt("net_refund_kobo"),
                r.getString("paystack_refund_id"), r.getString("paystack_error"), r.getString("payment_id"));
    }
}