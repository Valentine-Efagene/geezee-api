package com.geezee.api.ledger.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.ledger.domain.LedgerRows.*;

@Repository
public class LedgerRepository {
    private final JdbcSupport jdbc;

    public LedgerRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public PaidAmounts paidAmounts(String id, boolean lock) {
        return jdbc.one("select id,subtotal_kobo,delivery_fee_kobo,total_kobo from orders where id=? and status='paid'"
                + (lock ? " for update" : ""), (r, n) -> new PaidAmounts(r.getInt("subtotal_kobo"),
                r.getInt("delivery_fee_kobo"), r.getInt("total_kobo")), id);
    }

    public RefundTotals refundTotals(String id) {
        return jdbc.one("""
                select coalesce(sum(product_refund_kobo),0)::int product_refunded_kobo,
                    coalesce(sum(shipping_refund_kobo),0)::int shipping_refunded_kobo from order_refunds
                where order_id=? and status='processed'
                """, (r, n) -> new RefundTotals(r.getInt("product_refunded_kobo"),
                r.getInt("shipping_refunded_kobo")), id);
    }

    public void insertRefund(Refund refund) {
        jdbc.update("""
                insert into order_refunds(id,order_id,product_refund_kobo,shipping_refund_kobo,withheld_product_kobo,
                  deduction_kind,deduction_value,journal_entry_id,recorded_by_user_id,note,method,status,net_refund_kobo,
                  paystack_refund_id,paystack_error)
                values (?,?,?,?,?,cast(? as refund_deduction_kind),?,?,?,?,cast(? as refund_method),cast(? as refund_status),
                  ?,?,?)
                """, refund.id(), refund.orderId(), refund.product(), refund.shipping(), refund.withheld(),
                refund.kind(), refund.value(), refund.journalId(), refund.actor(), refund.note(), refund.method(),
                refund.status(), refund.netRefundKobo(), refund.paystackRefundId(), refund.paystackError());
    }

    public void linkRefundJournal(String refundId, String journalEntryId) {
        jdbc.update("update order_refunds set journal_entry_id=? where id=?", journalEntryId, refundId);
    }

    /** Includes failed refunds that reached Paystack, as it deducts them first and gives the money back later. */
    public long paystackRefundsSent() {
        return jdbc.scalar("""
                select coalesce(sum(net_refund_kobo),0)::bigint from order_refunds
                where method='paystack' and (paystack_refund_id is not null or status<>'failed')
                """, Long.class);
    }

    public long settlementDeductions() {
        return jdbc.scalar("""
                select coalesce(sum((metadata->>'deductionKobo')::bigint),0)::bigint from journal_entries
                where kind='paystack_settlement'
                """, Long.class);
    }

    /** Makes changes that depend on the fee totals below take turns, until the transaction ends. */
    public void lockFees() { jdbc.lock("select pg_advisory_xact_lock(hashtext('paystack-fees'))"); }

    /** Everything on 5100, whether booked with a payment or a payout. */
    public long feesBooked() {
        return jdbc.scalar("""
                select coalesce(sum(l.debit_kobo::bigint-l.credit_kobo),0)::bigint from journal_lines l
                join ledger_accounts a on a.id=l.account_id where a.code='5100'
                """, Long.class);
    }

    public long paymentFees() {
        return jdbc.scalar("select coalesce(sum(paystack_fee_kobo),0)::bigint from order_payments", Long.class);
    }

    /** Payouts synced before fees were booked with payments did not save the total, but booked all of it. */
    public long settlementFees() {
        return jdbc.scalar("""
                select coalesce(sum(coalesce((j.metadata->>'feesKobo')::bigint,
                  (select sum(l.debit_kobo) from journal_lines l join ledger_accounts a on a.id=l.account_id
                   where l.entry_id=j.id and a.code='5100'),0)),0)::bigint
                from journal_entries j where j.kind='paystack_settlement'
                """, Long.class);
    }

    /** False when the fee is already known. An order paid in full keeps it too, because its payment has the same id. */
    public boolean savePaymentFee(String paymentId, int fee) {
        if (jdbc.update("update order_payments set paystack_fee_kobo=? where id=? and paystack_fee_kobo is null", fee, paymentId) != 1) return false;
        jdbc.update("update orders set paystack_fee_kobo=? where id=?", fee, paymentId);
        return true;
    }

    /** Whether what was paid on this order is still held for the customer, and not yet a sale. */
    public boolean holdsDeposit(String orderId) {
        return Boolean.TRUE.equals(jdbc.scalar("""
                select o.plan_kind<>'full' and not exists(select 1 from journal_entries j where j.reference='deposit-release:'||o.id)
                from orders o where o.id=?
                """, Boolean.class, orderId));
    }

    /** Puts a fee that was found later in the same period as its payment. */
    public void dateFeeAsPaid(String paymentId) {
        jdbc.update("""
                update journal_entries fee set posted_at=paid.posted_at from journal_entries paid
                where fee.reference=? and paid.reference=?
                """, "payment-fee:" + paymentId, "order-payment:" + paymentId);
    }

    public boolean journalExists(String reference) {
        return jdbc.scalar("select id from journal_entries where reference=?", String.class, reference) != null;
    }

    public boolean insertJournal(String id, String reference, String kind, String description, JournalMetadata metadata) {
        return jdbc.update("""
                insert into journal_entries(id,reference,kind,description,metadata)
                values(?,?,cast(? as journal_entry_kind),?,cast(? as jsonb)) on conflict (reference) do nothing
                """, id, reference, kind, description, jdbc.writeJson(metadata)) != 0;
    }

    public String activeAccountId(String code) {
        return jdbc.scalar("select id from ledger_accounts where code=? and is_active", String.class, code);
    }

    public void insertLine(String id, String entry, String account, JournalLine line) {
        jdbc.update("insert into journal_lines(id,entry_id,account_id,debit_kobo,credit_kobo) values (?,?,?,?,?)",
                id, entry, account, line.debit(), line.credit());
    }

    public void seedAccount(String id, String code, String name, String type, int sort) {
        jdbc.update("""
                    insert into ledger_accounts(id,code,name,type,sort_order) values(?,?,?,cast(? as ledger_account_type),?)
                    on conflict (code) do nothing
                    """, id, code, name, type, sort);
    }
}
