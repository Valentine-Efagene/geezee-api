package com.geezee.api.claude.tools;

import static com.geezee.api.claude.tools.OrderTools.*;
import static com.geezee.api.claude.tools.Tool.*;

import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.stereotype.Component;

/** A customer is an email address, with or without an account. The shop's own accounts are left out. */
@Component
class CustomerTools implements ToolSet {
    private static final String ORDERED = "select o.*,lower(trim(o.customer_email)) email_key," + PAID + " paid_kobo," + REFUNDED + " refunded_kobo from orders o";
    private static final String PEOPLE = """
            with bought as (select email_key,(array_agg(customer_name order by created_at desc))[1] name,(array_agg(customer_phone order by created_at desc))[1] phone,
                (array_agg(id order by created_at desc))[1] latest_order_id,count(*) orders,count(*) filter (where status='paid') paid_orders,count(*) filter (where status='part_paid') being_paid,
                sum(paid_kobo)::bigint paid_kobo,sum(refunded_kobo)::bigint refunded_kobo,min(created_at) first_order_at,max(created_at) last_order_at
              from (%s) x where coalesce(email_key,'')<>'' group by email_key),
            people as (select coalesce(u.email_key,b.email_key) email,coalesce(nullif(trim(u.name),''),b.name) name,coalesce(u.phone,b.phone) phone,u.id account_id,u.created_at account_created_at,
                b.latest_order_id,coalesce(b.orders,0) orders,coalesce(b.paid_orders,0) paid_orders,coalesce(b.being_paid,0) being_paid,coalesce(b.paid_kobo,0) paid_kobo,
                coalesce(b.refunded_kobo,0) refunded_kobo,b.first_order_at,b.last_order_at
              from (select *,lower(email) email_key from users where role<>'admin') u full join bought b on b.email_key=u.email_key
              where not exists(select 1 from users s where s.role='admin' and lower(s.email)=coalesce(u.email_key,b.email_key)))
            """.formatted(ORDERED);

    @Override public List<Tool> tools() {
        return List.of(
            new Tool("search_customers", "Search customers", "Customers with or without an account: how often they order, what they have paid and when they last ordered. Use the accountId or latestOrderId with get_customer.",
                paged(text("search", "Name. Email or phone too, when contact details are shared"), flag("hasAccount", "Whether they have an account"), number("minPaidOrders", "At least this many fully paid orders", 0, 10_000),
                    number("quietForDays", "Ordered before, but not in this many days", 1, 3650), choice("sort", "recent if left out", "recent", "most_paid", "most_orders", "newest_account")), CustomerTools::search),
            new Tool("get_customer", "Get customer", "One customer: totals, every order, saved addresses, wishlist and reviews.",
                List.of(needed("customer", "Their accountId from search_customers, or the number or id of any of their orders")), CustomerTools::customer),
            new Tool("get_customer_report", "Get customer report", "New and returning customers by month for a year, how many come back, new accounts, and where customers are.", List.of(), CustomerTools::report));
    }

    private static Object search(Shop shop, Args a) {
        var account = a.flag("hasAccount");
        // Counted as one query, so the list of people sits inside it.
        var q = new Sql("select name" + shop.contacts("email,phone") + ",account_id,latest_order_id,orders,paid_orders,being_paid,paid_kobo,refunded_kobo,first_order_at,last_order_at,account_created_at from ("
                + PEOPLE + " select * from people) c where true");
        if (shop.contacts()) q.search(a.text("search"), "name", "email", "phone"); else q.search(a.text("search"), "name");
        q.when(account != null, Boolean.TRUE.equals(account) ? "account_id is not null" : "account_id is null").and("paid_orders>=?", a.number("minPaidOrders"))
                .and("last_order_at<now()-make_interval(days=>?)", a.number("quietForDays"));
        return shop.page(q, switch (a.text("sort", "recent")) {
            case "most_paid" -> "paid_kobo-refunded_kobo desc";
            case "most_orders" -> "orders desc";
            case "newest_account" -> "account_created_at desc nulls last";
            default -> "last_order_at desc nulls last";
        } + ",coalesce(account_id,latest_order_id)", a);
    }

    private static Object customer(Shop shop, Args a) {
        var typed = a.text("customer");
        var account = shop.one("select lower(email) email from users where id=? and role<>'admin'", typed);
        var email = account != null ? account.get("email") : shop.one("select lower(trim(customer_email)) email from orders where id=?", find(shop, typed)).get("email");
        var found = email == null ? null : shop.one(PEOPLE + " select name" + shop.contacts("email,phone")
                + ",account_id,orders,paid_orders,being_paid,paid_kobo,refunded_kobo,first_order_at,last_order_at,account_created_at from people where email=?", email);
        if (found == null) throw new Args.Refused("There is no customer for " + typed);
        var c = new LinkedHashMap<String, Object>(found);
        c.put("orderList", shop.rows("select o.id," + NUMBER + ",o.status,o.plan_kind payment_plan," + PIECES + ",o.total_kobo," + PAID + " paid_kobo," + REFUNDED + " refunded_kobo,"
                + "d.status delivery_status,o.created_at placed_at from orders o left join order_deliveries d on d.order_id=o.id where lower(trim(o.customer_email))=? order by o.created_at desc limit 100", email));
        c.put("addresses", shop.rows("select city,state,is_default" + shop.contacts("recipient_first_name,recipient_last_name,phone,whatsapp_number,address,landmark")
                + " from customer_addresses where user_id=? order by is_default desc,created_at", c.get("accountId")));
        c.put("wishlist", shop.rows("select p.name,p.slug,p.status,w.created_at saved_at from wishlist_items w join products p on p.id=w.product_id where w.user_id=? order by w.created_at desc", c.get("accountId")));
        c.put("reviews", shop.rows("select p.name product_name,r.rating,r.body,r.status,r.created_at from product_reviews r join products p on p.id=r.product_id join orders o on o.id=r.order_id "
                + "where lower(trim(o.customer_email))=? order by r.created_at desc limit 50", email));
        return c;
    }

    private static Object report(Shop shop, Args a) {
        var paid = "with sold as (select lower(trim(customer_email)) email,paid_at,total_kobo from orders where status='paid' and coalesce(trim(customer_email),'')<>''),"
                + "firsts as (select email,min(paid_at) first_at,count(*) orders,sum(total_kobo)::bigint total_kobo from sold group by email) ";
        var out = new LinkedHashMap<String, Object>();
        out.put("totals", shop.one(paid + "select count(*) customers,count(*) filter (where orders>1) came_back,round(100.0*count(*) filter (where orders>1)/nullif(count(*),0),1) came_back_percent,"
                + "coalesce(round(avg(total_kobo)),0)::bigint average_spent_kobo,(select count(*) from users where role<>'admin') accounts from firsts"));
        out.put("months", shop.rows(paid + """
                select to_char(m,'YYYY-MM') as month,count(distinct s.email) filter (where date_trunc('month',f.first_at at time zone 'Africa/Lagos')=m) new_customers,
                  count(distinct s.email) filter (where date_trunc('month',f.first_at at time zone 'Africa/Lagos')<m) returning_customers,
                  (select count(*) from users u where u.role<>'admin' and date_trunc('month',u.created_at at time zone 'Africa/Lagos')=m) new_accounts
                from generate_series(date_trunc('month',now() at time zone 'Africa/Lagos')-interval '11 months',date_trunc('month',now() at time zone 'Africa/Lagos'),interval '1 month') m
                left join sold s on date_trunc('month',s.paid_at at time zone 'Africa/Lagos')=m left join firsts f on f.email=s.email group by m order by m
                """));
        out.put("states", shop.rows("""
                select case when o.pickup then 'Pickup' else coalesce(l.state,'Unknown') end as state,count(distinct lower(trim(o.customer_email))) customers,count(*) orders,sum(o.total_kobo)::bigint total_kobo
                from orders o left join locations l on l.id=o.delivery_location_id where o.status='paid' group by 1 order by total_kobo desc limit 50
                """));
        return out;
    }
}
