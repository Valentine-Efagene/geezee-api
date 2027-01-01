package com.geezee.api.claude.tools;

import static com.geezee.api.claude.tools.OrderTools.NUMBER;
import static com.geezee.api.claude.tools.OrderTools.PAID;
import static com.geezee.api.claude.tools.OrderTools.REFUNDED;
import static com.geezee.api.claude.tools.Tool.*;

import com.geezee.api.ledger.domain.LedgerRows.ReportQuery;
import com.geezee.api.ledger.service.LedgerReportingService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class MoneyTools implements ToolSet {
    private static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    private final LedgerReportingService reporting;
    MoneyTools(LedgerReportingService reporting) { this.reporting = reporting; }

    @Override public List<Tool> tools() {
        return List.of(
            new Tool("get_finance_summary", "Get finance summary", "The books for a period, as on the finance page: product and delivery income, refunds, Paystack fees, cancellation fees kept and "
                + "what is left, split by day, week or month. Balances (Paystack clearing, bank, deposits held) are as of now, whatever the period. The last 30 days if no dates are given.",
                dated(choice("groupBy", "day if left out", "day", "week", "month")), this::summary),
            new Tool("get_sales_report", "Get sales report", "What sold in a period, from orders by the day they were fully paid: by day, week, month, product, option, collection, state, way of paying or sale price. "
                + "Use get_finance_summary for the books. The last 30 days if no dates are given.",
                dated(choice("groupBy", "product if left out", "day", "week", "month", "product", "option", "collection", "state", "payment_plan", "on_sale")), MoneyTools::sales),
            new Tool("list_payments", "List payments", "Every payment that came in through Paystack, newest first, with its fee and order. Includes each installment.",
                paged(dated(flag("feeMissing", "true for payments Paystack has not given a fee for"))), MoneyTools::payments),
            new Tool("list_refunds", "List refunds", "Refunds, newest first, with their status. failed and needs_attention need the owner.",
                paged(dated(choice("status", "Only this status", "pending", "processing", "processed", "failed", "needs_attention"),
                    choice("method", "How it was sent back", "paystack", "manual_transfer"))), MoneyTools::refunds),
            new Tool("list_settlements", "List settlements", "Payouts from Paystack to the shop's bank, newest first. deductionNaira is what Paystack kept back for refunds.",
                paged(dated()), MoneyTools::settlements),
            new Tool("list_ledger_entries", "List ledger entries", "The journal, newest first: every debit and credit.",
                paged(dated(choice("kind", "Only this kind", "order_payment", "order_refund", "paystack_settlement", "ledger_adjustment", "paystack_fee", "deposit_release", "cancellation_fee"),
                    text("account", "Account code, from get_reconciliation, e.g. 4000"), text("order", "Order number or id"))), MoneyTools::ledger),
            new Tool("get_reconciliation", "Check the books", "Whether the books balance now: every account's balance, entries that do not add up, deposits held against what part-paid customers have paid, paid orders missing "
                + "from the ledger, payments with no fee yet, and refunds that are stuck.", List.of(), this::reconciliation));
    }

    private static LocalDate first(Args a) { return a.day("from") != null ? a.day("from") : last(a).minusDays(29); }
    private static LocalDate last(Args a) { return a.day("to") != null ? a.day("to") : LocalDate.now(LAGOS); }

    /** Long enough to compare years, short enough to read. */
    private static void checkLength(Args a) {
        if (first(a).plusYears(3).isBefore(last(a))) throw new Args.Refused("Ask for at most three years at a time");
        if (last(a).isBefore(first(a))) throw new Args.Refused("to is before from");
    }

    private Object summary(Shop shop, Args a) {
        checkLength(a);
        var group = a.text("groupBy", "day");
        if ("day".equals(group) && first(a).plusDays(92).isBefore(last(a))) throw new Args.Refused("Use groupBy week or month for more than about three months");
        var from = first(a).atStartOfDay(LAGOS).toInstant();
        var to = last(a).plusDays(1).atStartOfDay(LAGOS).toInstant().minusNanos(1000);
        var out = new LinkedHashMap<String, Object>();
        out.put("from", first(a).toString()); out.put("to", last(a).toString());
        out.put("totals", reporting.summary(new ReportQuery(from, to, 1, null, null)));
        out.put("periods", shop.rows("""
                with periods as (select generate_series(date_trunc('%1$s',cast(? as date)::timestamp),cast(? as date)::timestamp,interval '1 %1$s')::date starts_on),
                booked as (select date_trunc('%1$s',j.posted_at at time zone 'Africa/Lagos')::date starts_on,c.code,l.debit_kobo::bigint debit,l.credit_kobo::bigint credit
                  from journal_entries j join journal_lines l on l.entry_id=j.id join ledger_accounts c on c.id=l.account_id
                  where (j.posted_at at time zone 'Africa/Lagos')::date between ? and ?)
                select p.starts_on,coalesce(sum(credit-debit) filter (where code in ('4000','4100','4200')),0)::bigint income_kobo,
                  coalesce(sum(debit-credit) filter (where code in ('4900','4910')),0)::bigint refunds_kobo,
                  coalesce(sum(debit-credit) filter (where code='5100'),0)::bigint paystack_fees_kobo
                from periods p left join booked b on b.starts_on=p.starts_on group by p.starts_on order by p.starts_on
                """.formatted(group), first(a), last(a), first(a), last(a)));
        return out;
    }

    private static Object sales(Shop shop, Args a) {
        checkLength(a);
        var group = a.text("groupBy", "product");
        var out = new LinkedHashMap<String, Object>();
        out.put("from", first(a).toString()); out.put("to", last(a).toString());
        var during = "o.status='paid' and (o.paid_at at time zone 'Africa/Lagos')::date between ? and ?";
        out.put("totals", shop.one("select count(*) orders,coalesce(sum((select sum(i.quantity) from order_items i where i.order_id=o.id)),0)::bigint pieces,"
                + "coalesce(sum(o.subtotal_kobo),0)::bigint products_kobo,coalesce(sum(o.delivery_fee_kobo),0)::bigint delivery_kobo,coalesce(sum(o.total_kobo),0)::bigint total_kobo,"
                + "coalesce(round(avg(o.total_kobo)),0)::bigint average_order_kobo,coalesce(sum(" + REFUNDED + "),0)::bigint refunded_since_kobo from orders o where " + during, first(a), last(a)));
        out.put("groupBy", group);
        var byOrder = switch (group) {
            case "day", "week", "month" -> "date_trunc('" + group + "',o.paid_at at time zone 'Africa/Lagos')::date::text";
            case "state" -> "case when o.pickup then 'Pickup' else coalesce(l.state,'Unknown') end";
            case "payment_plan" -> "case when o.plan_kind='full' then 'Paid in full' else o.plan_name||' ('||o.plan_kind||')' end";
            default -> null;
        };
        if (byOrder != null) {
            out.put("rows", shop.rows("select " + byOrder + " as name,count(*) orders,sum((select sum(i.quantity) from order_items i where i.order_id=o.id))::bigint pieces,"
                    + "sum(o.total_kobo)::bigint total_kobo,sum(" + REFUNDED + ")::bigint refunded_since_kobo from orders o left join locations l on l.id=o.delivery_location_id where "
                    + during + " group by 1 order by " + (List.of("day", "week", "month").contains(group) ? "1" : "total_kobo desc,1") + " limit 1100", first(a), last(a)));
            return out;
        }
        var byItem = switch (group) {
            case "option" -> "i.product_name||' ('||i.variant_label||')'";
            case "collection" -> "coalesce(k.name,'No collection')";
            case "on_sale" -> "case when i.list_price_kobo>i.unit_price_kobo then 'Sale price' else 'Normal price' end";
            default -> "i.product_name";
        };
        if ("collection".equals(group)) out.put("note", "A product in two collections counts in both, so these rows can add up to more than the totals.");
        out.put("rows", shop.rows("select " + byItem + " as name,count(distinct o.id) orders,sum(i.quantity)::bigint pieces,sum(i.quantity::bigint*i.unit_price_kobo)::bigint products_kobo,"
                + "sum(i.quantity::bigint*greatest(0,coalesce(i.list_price_kobo,i.unit_price_kobo)-i.unit_price_kobo))::bigint discount_kobo from order_items i join orders o on o.id=i.order_id "
                + ("collection".equals(group) ? "left join product_variants v on v.id=i.variant_id left join product_collections pc on pc.product_id=v.product_id left join collections k on k.id=pc.collection_id " : "")
                + "where " + during + " group by 1 order by products_kobo desc,1 limit 200", first(a), last(a)));
        return out;
    }

    private static Object payments(Shop shop, Args a) {
        var q = new Sql("select o.id order_id," + NUMBER + ",o.customer_name,o.status order_status,o.plan_kind payment_plan,p.amount_kobo,p.paystack_fee_kobo,p.paystack_transaction_id,p.reference,p.paid_at "
                + "from order_payments p join orders o on o.id=p.order_id where p.paid_at is not null")
                .when(a.on("feeMissing"), "p.paystack_fee_kobo is null and p.paystack_transaction_id is not null").between("p.paid_at", a);
        var totals = shop.one("select count(*) payments,coalesce(sum(amount_kobo),0)::bigint amount_kobo,coalesce(sum(paystack_fee_kobo),0)::bigint paystack_fees_kobo from (" + q + ") matched", q.values.toArray());
        var page = shop.page(q, "p.paid_at desc,p.id", a);
        page.put("totals", totals);
        return page;
    }

    private static Object refunds(Shop shop, Args a) {
        var q = new Sql("select o.id order_id," + NUMBER + ",o.customer_name,r.status,r.method,r.net_refund_kobo refunded_kobo,r.product_refund_kobo,r.shipping_refund_kobo,r.withheld_product_kobo withheld_kobo,"
                + "r.note,r.paystack_error,r.created_at,j.posted_at booked_at from order_refunds r join orders o on o.id=r.order_id left join journal_entries j on j.id=r.journal_entry_id where true")
                .and("r.status=cast(? as refund_status)", a.text("status")).and("r.method=cast(? as refund_method)", a.text("method")).between("coalesce(j.posted_at,r.created_at)", a);
        var totals = shop.one("select count(*) refunds,coalesce(sum(refunded_kobo),0)::bigint refunded_kobo,coalesce(sum(refunded_kobo) filter (where status='processed'),0)::bigint processed_kobo from (" + q + ") matched", q.values.toArray());
        var page = shop.page(q, "r.created_at desc,r.id", a);
        page.put("totals", totals);
        return page;
    }

    private static Object settlements(Shop shop, Args a) {
        var q = new Sql("""
                select j.posted_at,coalesce((select sum(l.debit_kobo-l.credit_kobo) from journal_lines l join ledger_accounts c on c.id=l.account_id
                    where l.entry_id=j.id and c.code='1200'),0)::bigint to_bank_kobo,(j.metadata->>'deductionKobo')::bigint deduction_kobo,
                  (j.metadata->>'feesKobo')::bigint fees_kobo,j.metadata->>'paystackSettlementId' paystack_settlement_id
                from journal_entries j where j.kind='paystack_settlement'""").between("j.posted_at", a);
        var totals = shop.one("select count(*) settlements,coalesce(sum(to_bank_kobo),0)::bigint to_bank_kobo from (" + q + ") matched", q.values.toArray());
        var page = shop.page(q, "j.posted_at desc,j.id", a);
        page.put("totals", totals);
        return page;
    }

    private static Object ledger(Shop shop, Args a) {
        var order = a.text("order") == null ? null : OrderTools.find(shop, a.text("order"));
        return shop.page(new Sql("""
                select j.posted_at,j.kind,j.description,upper(left(j.metadata->>'orderId',8)) order_number,
                  (select jsonb_agg(jsonb_build_object('account',c.code||' '||c.name,'debitKobo',l.debit_kobo,'creditKobo',l.credit_kobo) order by l.credit_kobo,c.code)
                    from journal_lines l join ledger_accounts c on c.id=l.account_id where l.entry_id=j.id) lines
                from journal_entries j where true""").and("j.kind=cast(? as journal_entry_kind)", a.text("kind"))
                .and("exists(select 1 from journal_lines l join ledger_accounts c on c.id=l.account_id where l.entry_id=j.id and c.code=?)", a.text("account"))
                .and("j.metadata->>'orderId'=?", order).between("j.posted_at", a), "j.posted_at desc,j.id", a);
    }

    private Object reconciliation(Shop shop, Args a) {
        var out = new LinkedHashMap<String, Object>();
        out.put("accounts", reporting.accounts());
        var unbalanced = shop.rows("""
                select j.posted_at,j.kind,j.description,sum(l.debit_kobo)::bigint debit_kobo,sum(l.credit_kobo)::bigint credit_kobo from journal_entries j
                join journal_lines l on l.entry_id=j.id group by j.id having sum(l.debit_kobo::bigint)<>sum(l.credit_kobo::bigint) order by j.posted_at desc limit 20
                """);
        var missing = shop.rows("select o.id," + NUMBER + ",o.total_kobo,o.paid_at from orders o where o.status='paid' and o.total_kobo>0 and not exists(select 1 from journal_entries j "
                + "where j.metadata->>'orderId'=o.id and j.kind in ('order_payment','deposit_release')) order by o.paid_at desc limit 20");
        var deposits = shop.one("select coalesce(sum(" + PAID + "-coalesce((select sum(r.product_refund_kobo+r.shipping_refund_kobo) from order_refunds r where r.order_id=o.id and r.status='processed'),0)),0)::bigint paid_kobo "
                + "from orders o where o.status='part_paid'");
        long held = reporting.summary(null).depositsHeldKobo(), owed = ((Number) deposits.get("paidKobo")).longValue();
        out.put("balanced", unbalanced.isEmpty());
        out.put("entriesThatDoNotAddUp", unbalanced);
        out.put("paidOrdersNotInLedger", missing);
        out.put("depositsHeldKobo", held);
        out.put("paidOnPartPaidOrdersKobo", owed);
        out.put("depositsNote", "A difference can be a cancelled order whose money has not gone back yet.");
        out.put("paymentsWithoutFee", reporting.summary(null).paymentsWithoutFeeCount());
        out.put("refundsToLookAt", shop.rows("select " + NUMBER + ",r.status,r.net_refund_kobo refunded_kobo,r.paystack_error,r.created_at from order_refunds r join orders o on o.id=r.order_id "
                + "where r.status in ('failed','needs_attention') or r.status in ('pending','processing') and r.created_at<now()-interval '3 days' order by r.created_at limit 50"));
        return out;
    }
}
