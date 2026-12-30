package com.geezee.api.ledger.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.ledger.domain.LedgerRows.*;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

@Repository
public class LedgerReportingRepository {
    private final JdbcSupport jdbc;

    public LedgerReportingRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public RefundStats refundStats(ReportQuery query) {
        var sql = period("""
                select count(*) refund_count,coalesce(sum(withheld_product_kobo),0) withheld_restocking_kobo
                from order_refunds where status='processed'
                """, "created_at", query);
        return jdbc.one(sql.sql.toString(), (r, n) -> new RefundStats(r.getLong("refund_count"),
                r.getLong("withheld_restocking_kobo")), sql.args.toArray());
    }

    public long paidOrderCount(ReportQuery query) {
        var sql = period("select count(*) paid_order_count from orders where status='paid'", "coalesce(paid_at,updated_at)", query);
        return jdbc.scalar(sql.sql.toString(), Long.class, sql.args.toArray());
    }

    /** All time, like the balances: until these fees are known, clearing is higher than what Paystack will pay out. */
    public long paymentsWithoutFee() {
        return jdbc.scalar("""
                select count(*) from orders where status='paid' and paystack_fee_kobo is null and paystack_transaction_id is not null
                """, Long.class);
    }

    public long balance(String code, ReportQuery query) {
        var sql = period("""
                select coalesce(sum(case when a.type='revenue' then l.credit_kobo::bigint-l.debit_kobo
                    else l.debit_kobo::bigint-l.credit_kobo end),0) balance
                from ledger_accounts a join journal_lines l on l.account_id=a.id
                join journal_entries j on j.id=l.entry_id where true
                """, "j.posted_at", query);
        sql.add(" and a.code=?", code);
        return jdbc.scalar(sql.sql.toString(), BigDecimal.class, sql.args.toArray()).longValue();
    }

    public List<Account> accounts() {
        return jdbc.rows("""
                select a.code,a.name,a.type,coalesce(sum(case when a.type='revenue' then l.credit_kobo::bigint-l.debit_kobo
                    else l.debit_kobo::bigint-l.credit_kobo end),0) balance_kobo
                from ledger_accounts a left join journal_lines l on l.account_id=a.id
                where a.is_active group by a.id order by a.sort_order
                """, (r, n) -> new Account(r.getString("code"), r.getString("name"),
                r.getString("type"), r.getBigDecimal("balance_kobo")));
    }

    public List<JournalEntry> journal(ReportQuery query) {
        var sql = period("select j.* from journal_entries j where true", "j.posted_at", query);
        if (query.kind() != null) sql.add(" and j.kind=cast(? as journal_entry_kind)", query.kind());
        if (query.account() != null && !query.account().isBlank()) sql.add("""
                 and exists (select 1 from journal_lines fl join ledger_accounts fa on fa.id=fl.account_id
                  where fl.entry_id=j.id and fa.code=?)
                """, query.account().trim());
        // A payment and its fee share a time, so the fee is listed as the later one.
        sql.add(" order by j.posted_at desc,j.reference desc limit ?", query.limit());
        return jdbc.rows(sql.sql.toString(), this::entry, sql.args.toArray());
    }

    public List<RefundRow> refunds(ReportQuery query) {
        var sql = period("""
                select r.id,r.order_id,r.product_refund_kobo,r.shipping_refund_kobo,r.withheld_product_kobo,r.net_refund_kobo,
                  r.method::text,r.status::text,r.paystack_refund_id,r.note,r.created_at,o.customer_name
                from order_refunds r join orders o on o.id=r.order_id where true
                """, "r.created_at", query);
        sql.sql.append(" order by r.created_at desc limit 200");
        return jdbc.rows(sql.sql.toString(), (r, n) -> new RefundRow(r.getString("id"), r.getString("order_id"),
                r.getInt("product_refund_kobo"), r.getInt("shipping_refund_kobo"), r.getInt("withheld_product_kobo"),
                r.getInt("net_refund_kobo"), r.getString("method"), r.getString("status"), r.getString("paystack_refund_id"),
                r.getString("note"), JdbcSupport.instant(r, "created_at"), r.getString("customer_name")), sql.args.toArray());
    }

    public List<JournalEntry> orderJournal(String id) {
        return jdbc.rows("""
                select j.* from journal_entries j where j.reference in (?,?)
                  or exists(select 1 from order_refunds r where r.order_id=? and r.journal_entry_id=j.id)
                order by j.posted_at desc,j.reference desc
                """, this::entry, "order-payment:" + id, "payment-fee:" + id, id);
    }

    public List<JournalLineView> lines(String id, boolean lineId) {
        return jdbc.rows("select " + (lineId ? "l.id," : "") + """
                l.debit_kobo,l.credit_kobo,a.code account_code,a.name account_name
                from journal_lines l join ledger_accounts a on a.id=l.account_id where l.entry_id=?
                """,
                (r, n) -> new JournalLineView(lineId ? r.getString("id") : null, r.getInt("debit_kobo"),
                        r.getInt("credit_kobo"), r.getString("account_code"), r.getString("account_name")), id);
    }

    private JournalEntry entry(ResultSet r, int n) throws SQLException {
        return new JournalEntry(r.getString("id"), r.getString("reference"), r.getString("kind"),
                JdbcSupport.instant(r, "posted_at"), r.getString("description"), jdbc.readJson(r, "metadata"));
    }

    private static Sql period(String start,String column,ReportQuery query) {
        var sql = new Sql(new StringBuilder(start),new ArrayList<>());
        if (query != null) {
            if (query.from() != null) sql.add(" and " + column + ">=?",Timestamp.from(query.from()));
            if (query.to() != null) sql.add(" and " + column + "<=?",Timestamp.from(query.to()));
        }
        return sql;
    }
    private record Sql(StringBuilder sql, List<Object> args) {
        void add(String clause,Object value) { sql.append(clause); args.add(value); }
    }
}
