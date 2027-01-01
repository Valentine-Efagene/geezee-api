package com.geezee.api.claude.tools;

import static com.geezee.api.claude.tools.Tool.*;
import static com.geezee.api.orders.repository.OrderPaymentRepository.PAST_GRACE;
import static com.geezee.api.orders.repository.OrderPaymentRepository.TODAY;

import com.geezee.api.deliveries.repository.DeliveryRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class OrderTools implements ToolSet {
    static final String NUMBER = "upper(left(o.id,8)) order_number";
    static final String PIECES = "(select string_agg(i.product_name||' ('||i.variant_label||') × '||i.quantity,'; ' order by i.id) from order_items i where i.order_id=o.id) pieces";
    /** What has come in. Orders paid while an older version ran have no payment rows. */
    static final String PAID = "coalesce((select sum(p.amount_kobo) from order_payments p where p.order_id=o.id and p.paid_at is not null),case when o.status='paid' then o.total_kobo else 0 end)::bigint";
    /** What has gone back to the customer. */
    static final String REFUNDED = "coalesce((select sum(r.net_refund_kobo) from order_refunds r where r.order_id=o.id and r.status='processed'),0)::bigint";
    private static final String[] DELIVERY = {"none", "preparing", "shipped", "out_for_delivery", "failed", "returned_to_store", "delivered", "ready_for_pickup", "picked_up"};
    private static final String STATUS_HELP = "placed is waiting for its first payment, part_paid is an installment or pre-order still being paid, paid is fully paid";

    @Override public List<Tool> tools() {
        return List.of(
            new Tool("search_orders", "Search orders", "Find orders, newest first, with what was bought, paid and refunded, and where delivery stands. totals covers every match, not only this page.",
                paged(dated(text("search", "Order number, customer name or product name. Email or phone too, when contact details are shared"),
                    choice("status", STATUS_HELP, "placed", "part_paid", "paid", "cancelled"),
                    choice("paymentPlan", "How the order is paid for", "full", "installment", "preorder"),
                    choice("delivery", "Where delivery stands. none is not started", DELIVERY),
                    flag("pickup", "true for orders the customer collects, false for deliveries"),
                    flag("late", "true for orders with a payment past its due date"),
                    text("state", "Delivery state, e.g. Lagos"),
                    choice("datedBy", "Which date from and to use. placed if left out", "placed", "paid"))), OrderTools::search),
            new Tool("get_order", "Get order", "Everything about one order: pieces, payments, installments, refunds, delivery history, cancellation and reviews.",
                List.of(needed("order", "Order number, such as 1A2B3C4D, or the full order id")), OrderTools::order),
            new Tool("list_installments", "List installments owed", "Payments still to come on part-paid orders, earliest due first, with who owes them. Use it for who is late and how much is expected.",
                paged(choice("due", "late is past its date, past_grace is later than the plan allows, this_week is the next 7 days. all if left out", "all", "late", "past_grace", "this_week"),
                    choice("paymentPlan", "Only this kind", "installment", "preorder")), OrderTools::installments),
            new Tool("list_deliveries", "List deliveries", "Orders to send out, on their way, in trouble or done, longest-waiting first.",
                paged(choice("view", "to_fulfil (if left out) is everything paid, in the shop and not with the customer yet", "to_fulfil", "not_started", "on_the_way", "in_trouble", "done"),
                    text("state", "Delivery state, e.g. Lagos")), OrderTools::deliveries),
            new Tool("list_cancellations", "List cancellations", "Orders cancelled, or that someone asked to cancel, with the reason and the shop's decision.",
                paged(dated(choice("status", "requested is waiting for the shop", "requested", "approved", "declined"))), OrderTools::cancellations));
    }

    private static Object search(Shop shop, Args a) {
        var q = new Sql("select o.id," + NUMBER + ",o.status,o.customer_name" + shop.contacts("o.customer_email,o.customer_phone") + "," + PIECES
                + ",o.total_kobo," + PAID + " paid_kobo," + REFUNDED + " refunded_kobo,o.plan_kind payment_plan,o.plan_name,o.pickup,l.city,l.state,"
                + "d.status delivery_status,c.status cancellation_status,o.created_at placed_at,o.paid_at from orders o "
                + "left join locations l on l.id=o.delivery_location_id left join order_deliveries d on d.order_id=o.id "
                + "left join order_cancellations c on c.order_id=o.id where true");
        var typed = a.text("search");
        var products = "(select string_agg(i.product_name,' ') from order_items i where i.order_id=o.id)";
        if (typed != null) typed = typed.replaceFirst("^#", "");
        if (shop.contacts()) q.search(typed, "o.id", "o.customer_name", products, "o.customer_email", "o.customer_phone");
        else q.search(typed, "o.id", "o.customer_name", products);
        q.and("o.status=cast(? as order_status)", a.text("status")).and("o.plan_kind=?", a.text("paymentPlan")).and("o.pickup=?", a.flag("pickup"))
                .and("coalesce(d.status::text,'none')=?", a.text("delivery")).and("lower(l.state)=lower(?)", a.text("state"))
                .when(a.on("late"), "o.status='part_paid' and exists(select 1 from order_installments i where i.order_id=o.id and i.paid_at is null and i.due_on<" + TODAY + ")")
                .between("paid".equals(a.text("datedBy")) ? "o.paid_at" : "o.created_at", a);
        var totals = shop.one("select count(*) orders,coalesce(sum(total_kobo),0)::bigint ordered_kobo,coalesce(sum(paid_kobo),0)::bigint paid_kobo,"
                + "coalesce(sum(refunded_kobo),0)::bigint refunded_kobo from (" + q + ") matched", q.values.toArray());
        var page = shop.page(q, "o.created_at desc,o.id", a);
        page.put("totals", totals);
        return page;
    }

    /** The order's id, from its number or its id. */
    static String find(Shop shop, String typed) {
        var given = typed.replaceFirst("^#", "").toLowerCase(java.util.Locale.ROOT);
        var found = shop.rows("select id from orders where id=? or left(id,8)=? limit 2", given, given);
        if (found.isEmpty()) throw new Args.Refused("There is no order " + typed);
        if (found.size() > 1) throw new Args.Refused("More than one order has that number. Use the full id from search_orders");
        return (String) found.get(0).get("id");
    }

    private static Object order(Shop shop, Args a) {
        var id = find(shop, a.text("order"));
        var order = new LinkedHashMap<String, Object>(shop.one("select o.id," + NUMBER + ",o.status,o.customer_name" + shop.contacts("o.customer_email,o.customer_phone")
                + ",o.user_id is not null has_account,o.subtotal_kobo,o.delivery_fee_kobo,o.total_kobo," + PAID + " paid_kobo," + REFUNDED + " refunded_kobo,"
                + "o.plan_kind payment_plan,o.plan_name,o.plan_grace_days,o.plan_fee_bps cancellation_fee_bps,o.cancellation_fee_kobo cancellation_fee_kept_kobo,"
                + "o.status='part_paid' and " + PAST_GRACE + " past_grace,o.pickup,l.city,l.state" + shop.contacts("l.address,l.landmark,l.recipient_first_name,l.recipient_last_name,l.phone delivery_phone,l.whatsapp_number")
                + ",o.created_at placed_at,o.paid_at from orders o left join locations l on l.id=o.delivery_location_id where o.id=?", id));
        order.put("pieces", shop.rows("""
                select i.product_name,i.variant_label,i.colour,i.quantity,i.unit_price_kobo,i.list_price_kobo price_before_sale_kobo,v.sku,
                  i.allocated_at is not null set_aside from order_items i left join product_variants v on v.id=i.variant_id where i.order_id=? order by i.id
                """, id));
        order.put("payments", shop.rows("""
                select amount_kobo,paystack_fee_kobo,paystack_transaction_id,reference,paid_at from order_payments where order_id=? and paid_at is not null order by paid_at
                """, id));
        order.put("installments", shop.rows("select position,amount_kobo,due_on,paid_at,paid_at is null and due_on<" + TODAY + " late from order_installments where order_id=? order by position", id));
        order.put("refunds", shop.rows("""
                select net_refund_kobo refunded_kobo,product_refund_kobo,shipping_refund_kobo,withheld_product_kobo withheld_kobo,method,status,note,paystack_error,
                  created_at from order_refunds where order_id=? order by created_at
                """, id));
        order.put("delivery", shop.one("select status,rider_name" + shop.contacts("rider_phone") + """
                ,company,tracking_number,updated_at,rider_link_issued_at,rider_link_opened_at,rider_confirmed_at,handoff_confirm_attempts wrong_codes_tried
                 from order_deliveries where order_id=?""", id));
        order.put("deliveryHistory", shop.rows("""
                select status,note told_customer,reason shop_reason,correction,retry_on,created_at from order_delivery_events where order_id=? order by created_at,id
                """, id));
        order.put("cancellation", shop.one("select status,reason customer_reason,shop_reason,note,requested_at,decided_at from order_cancellations where order_id=?", id));
        order.put("reviews", shop.rows("""
                select p.name product_name,r.rating,r.body,r.status from product_reviews r join products p on p.id=r.product_id where r.order_id=? order by r.created_at
                """, id));
        return order;
    }

    private static Object installments(Shop shop, Args a) {
        var q = new Sql("select o.id," + NUMBER + ",o.customer_name" + shop.contacts("o.customer_email,o.customer_phone") + ",o.plan_name,o.plan_kind payment_plan,i.position,"
                + "(select count(*) from order_installments n where n.order_id=o.id)::int of_payments,i.amount_kobo,i.due_on,greatest(0," + TODAY + "-i.due_on) days_late,"
                + "i.due_on+o.plan_grace_days<" + TODAY + " past_grace,o.total_kobo-" + PAID + " order_outstanding_kobo,c.status cancellation_status "
                + "from order_installments i join orders o on o.id=i.order_id left join order_cancellations c on c.order_id=o.id where o.status='part_paid' and i.paid_at is null")
                .and("o.plan_kind=?", a.text("paymentPlan"));
        switch (a.text("due", "all")) {
            case "late" -> q.when(true, "i.due_on<" + TODAY);
            case "past_grace" -> q.when(true, "i.due_on+o.plan_grace_days<" + TODAY);
            case "this_week" -> q.when(true, "i.due_on between " + TODAY + " and " + TODAY + "+7");
            default -> { }
        }
        var totals = shop.one("select count(distinct id) orders,count(*) payments,coalesce(sum(amount_kobo),0)::bigint owed_kobo from (" + q + ") matched", q.values.toArray());
        var page = shop.page(q, "i.due_on,o.id,i.position", a);
        page.put("totals", totals);
        return page;
    }

    private static Object deliveries(Shop shop, Args a) {
        var ready = DeliveryRepository.READY;
        var q = new Sql("select o.id," + NUMBER + ",o.customer_name" + shop.contacts("o.customer_phone,l.address,d.rider_phone") + "," + PIECES + ",o.pickup,l.city,l.state,"
                + "coalesce(d.status::text,'none') delivery_status,d.rider_name,d.company,d.tracking_number," + ready + " ready_since,d.updated_at last_update,"
                + "coalesce(c.status,'')='requested' cancellation_requested from orders o left join locations l on l.id=o.delivery_location_id "
                + "left join order_deliveries d on d.order_id=o.id left join order_cancellations c on c.order_id=o.id where " + switch (a.text("view", "to_fulfil")) {
                    case "not_started" -> DeliveryRepository.TO_FULFIL + " and d.status is null";
                    case "on_the_way" -> DeliveryRepository.TO_FULFIL + " and d.status in ('shipped','out_for_delivery')";
                    case "in_trouble" -> DeliveryRepository.TO_FULFIL + " and d.status in ('failed','returned_to_store')";
                    case "done" -> "d.status in ('delivered','picked_up')";
                    default -> DeliveryRepository.TO_FULFIL;
                }).and("lower(l.state)=lower(?)", a.text("state"));
        return shop.page(q, "done".equals(a.text("view")) ? "d.updated_at desc,o.id" : ready + ",o.id", a);
    }

    private static Object cancellations(Shop shop, Args a) {
        return shop.page(new Sql("select o.id," + NUMBER + ",o.customer_name,o.status order_status,c.status,c.reason customer_reason,c.shop_reason,c.note,o.total_kobo,"
                + PAID + " paid_kobo," + REFUNDED + " refunded_kobo,o.cancellation_fee_kobo fee_kept_kobo,c.requested_at,c.decided_at "
                + "from order_cancellations c join orders o on o.id=c.order_id where true")
                .and("c.status=?", a.text("status")).between("c.requested_at", a), "c.requested_at desc,o.id", a);
    }
}
