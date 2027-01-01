package com.geezee.api.claude.tools;

import static com.geezee.api.claude.tools.Tool.*;
import static com.geezee.api.orders.repository.OrderPaymentRepository.TODAY;

import com.geezee.api.preorders.repository.PreOrderRepository;
import com.geezee.api.preorders.repository.PreOrderRepository.Wanted;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class CatalogueTools implements ToolSet {
    private static final String SOLD = "coalesce((select sum(i.quantity) from order_items i join orders o on o.id=i.order_id join product_variants sv on sv.id=i.variant_id where sv.product_id=p.id and o.status='paid'),0)::bigint";
    private static final String STOCK = "coalesce((select sum(v.stock) from product_variants v where v.product_id=p.id),0)::bigint";
    private static final String WISHES = "(select count(*) from wishlist_items w where w.product_id=p.id)";
    private static final String LOWEST = "(select min(v.price_kobo) from product_variants v where v.product_id=p.id and v.price_kobo>0)";
    private final PreOrderRepository preOrders;
    CatalogueTools(PreOrderRepository preOrders) { this.preOrders = preOrders; }

    @Override public List<Tool> tools() {
        return List.of(
            new Tool("search_products", "Search products", "Find products with price, stock, pieces sold, wishlist saves, people waiting and rating. Sort by best_selling or most_wished to see what customers want.",
                paged(text("search", "Product name, slug, colour or SKU"), choice("status", "draft is hidden from shoppers", "draft", "coming_soon", "published"),
                    text("collection", "Collection name or slug"), choice("texture", "Hair texture", "straight", "wavy", "curly"), choice("laceType", "Lace", "13x4", "13x6", "4x4", "5x5", "none"),
                    choice("stock", "low is 1 to 2 pieces of some option, out is none of any option", "in", "low", "out"),
                    choice("sort", "newest if left out", "newest", "name", "best_selling", "most_wished", "lowest_stock", "lowest_price", "highest_price")), CatalogueTools::search),
            new Tool("get_product", "Get product", "One product: text, every option with price, sale price and stock, photos, collections, the payment plans and sales that cover it, rating and recent sales.",
                List.of(needed("product", "Product id or slug, from search_products")), CatalogueTools::product),
            new Tool("list_stock", "List stock", "Every option by pieces left, lowest first, with how many sold in the last 30 days and how many pre-orders are waiting. Use it to decide what to buy in.",
                paged(number("maxStock", "Only options with this many pieces or fewer", 0, 100_000), choice("status", "Product status", "draft", "coming_soon", "published"), text("search", "Product name, option or SKU")), CatalogueTools::stock),
            new Tool("list_collections", "List collections", "Collections and how many products are in each.", List.of(), (shop, a) -> shop.rows("""
                select c.id,c.slug,c.name,c.description,c.sort_order,count(p.id) products,count(p.id) filter (where p.status='published') published
                from collections c left join product_collections pc on pc.collection_id=c.id left join products p on p.id=pc.product_id group by c.id order by c.sort_order,c.name
                """)),
            new Tool("list_to_stock", "List pre-orders to stock", "Options people have paid towards that the shop does not have yet, longest-waiting first: how many are waiting, what they have paid and still owe. "
                + "To see the people, use search_orders with paymentPlan preorder.", List.of(), (shop, a) -> preOrders.wanted().stream().map(CatalogueTools::wanted).toList()),
            new Tool("list_payment_plans", "List payment plans", "The ways to pay the shop has set up: each payment's share and day, grace period, cancellation fee, the products it covers, and how many orders use it.",
                List.of(), CatalogueTools::plans),
            new Tool("list_sales", "List sales", "Sales and promotions, latest first, with every discount, and what was sold at a sale price while each ran.",
                List.of(choice("state", "scheduled has not started", "draft", "scheduled", "live", "ended")), CatalogueTools::sales),
            new Tool("list_reviews", "List reviews", "Product reviews, newest first. pending is waiting for the shop to check.",
                paged(dated(choice("status", "Only this status", "pending", "published", "rejected"), text("product", "Product name or slug"), number("maxRating", "Only this many stars or fewer", 1, 5))), CatalogueTools::reviews),
            new Tool("list_waitlist", "List old waitlist", "People on the free waitlist and back-in-stock lists from before paid pre-orders replaced them, newest first. Nobody new can join.",
                paged(text("product", "Product name or slug"), flag("told", "true for people already emailed, false for those who were not")), CatalogueTools::waitlist));
    }

    private static Object search(Shop shop, Args a) {
        var q = new Sql("select p.id,p.slug,p.name,p.status,p.texture,p.colour,p.lace_type,p.is_new_season,p.featured_sort_order featured_position,"
                + LOWEST + " lowest_price_kobo,(select max(v.price_kobo) from product_variants v where v.product_id=p.id) highest_price_kobo,"
                + "(select min(variant_shown_price_kobo(v.id)) from product_variants v where v.product_id=p.id and v.price_kobo>0) lowest_price_now_kobo,"
                + "(select count(*) from product_variants v where v.product_id=p.id) options," + STOCK + " stock," + SOLD + " pieces_sold," + WISHES + " wishlist_saves,"
                + "(select round(avg(r.rating),1) from product_reviews r where r.product_id=p.id and r.status='published') rating,p.created_at from products p where true")
                .search(a.text("search"), "p.name", "p.slug", "p.colour", "(select string_agg(v.sku,' ') from product_variants v where v.product_id=p.id)")
                .and("p.status=cast(? as product_status)", a.text("status")).and("p.texture=cast(? as hair_texture)", a.text("texture")).and("p.lace_type=cast(? as lace_type)", a.text("laceType"))
                .and("exists(select 1 from product_collections pc join collections c on c.id=pc.collection_id where pc.product_id=p.id and (lower(c.name)=lower(?) or c.slug=lower(?)))", a.text("collection"));
        switch (a.text("stock", "")) {
            case "in" -> q.when(true, STOCK + ">0");
            case "out" -> q.when(true, STOCK + "=0");
            case "low" -> q.when(true, "exists(select 1 from product_variants v where v.product_id=p.id and v.stock between 1 and 2)");
            default -> { }
        }
        return shop.page(q, switch (a.text("sort", "newest")) {
            case "name" -> "p.name,p.id";
            case "best_selling" -> SOLD + " desc,p.id";
            case "most_wished" -> WISHES + " desc,p.id";
            case "lowest_stock" -> STOCK + ",p.id";
            case "lowest_price" -> LOWEST + " nulls last,p.id";
            case "highest_price" -> LOWEST + " desc nulls last,p.id";
            default -> "p.created_at desc,p.id";
        }, a);
    }

    private static Object product(Shop shop, Args a) {
        var found = shop.one("""
                select id,slug,name,status,texture,colour,lace_type,is_new_season,featured_sort_order featured_position,description,care_guide,delivery_info,
                  takes_preorders(id) takes_pre_orders,created_at,updated_at from products where id=? or slug=? limit 1
                """, a.text("product"), a.text("product"));
        if (found == null) throw new Args.Refused("There is no product " + a.text("product"));
        var id = found.get("id");
        var p = new LinkedHashMap<String, Object>(found);
        p.put("options", shop.rows("""
                select v.id,v.sku,o.option_label label,v.length,v.density,o.colour,v.price_kobo,variant_shown_price_kobo(v.id) price_now_kobo,v.stock,v.is_default
                from product_variants v join variant_options o on o.variant_id=v.id where v.product_id=? order by v.is_default desc,v.price_kobo,v.id
                """, id));
        p.put("photos", shop.rows("select kind,url,alt,colour from product_media where product_id=? order by sort_order,id", id));
        p.put("collections", shop.rows("select c.name,c.slug from collections c join product_collections pc on pc.collection_id=c.id where pc.product_id=? order by c.sort_order", id));
        p.put("paymentPlans", shop.rows("select id,name,kind from payment_plans p where active and (all_products or exists(select 1 from payment_plan_products x where x.plan_id=p.id and x.product_id=?)) order by kind,name", id));
        p.put("discounts", shop.rows("select s.name sale," + STATE + " state,s.starts_on,s.ends_on,o.option_label option,l.name only_for_plan,r.percent_bps,r.amount_kobo amount_off_kobo from sale_rules r "
                + "join sales s on s.id=r.sale_id left join variant_options o on o.variant_id=r.variant_id left join payment_plans l on l.id=r.plan_id where r.product_id=? order by s.starts_on desc limit 30", id));
        p.put("reviews", shop.one("select count(*) filter (where status='published') published,count(*) filter (where status='pending') to_check,round(avg(rating) filter (where status='published'),1) average from product_reviews where product_id=?", id));
        p.put("wishlistSaves", shop.one("select count(*) n from wishlist_items where product_id=?", id).get("n"));
        p.put("soldByMonth", shop.rows("""
                select to_char(o.paid_at at time zone 'Africa/Lagos','YYYY-MM') as month,sum(i.quantity)::bigint pieces,sum(i.quantity::bigint*i.unit_price_kobo)::bigint products_kobo
                from order_items i join orders o on o.id=i.order_id join product_variants v on v.id=i.variant_id
                where v.product_id=? and o.status='paid' and o.paid_at>now()-interval '12 months' group by 1 order by 1 desc
                """, id));
        return p;
    }

    private static Object stock(Shop shop, Args a) {
        return shop.page(new Sql("""
                select v.id variant_id,p.id product_id,p.name product_name,p.status product_status,vo.option_label,v.sku,v.price_kobo,v.stock,
                  coalesce((select sum(i.quantity) from order_items i join orders o on o.id=i.order_id where i.variant_id=v.id and o.status='paid' and o.paid_at>now()-interval '30 days'),0)::bigint sold_last_30_days,
                  (select count(*) from order_items i join orders o on o.id=i.order_id where i.variant_id=v.id and i.allocated_at is null and o.plan_kind='preorder' and o.status in ('part_paid','paid')) pre_orders_waiting
                from product_variants v join products p on p.id=v.product_id join variant_options vo on vo.variant_id=v.id where true""")
                .and("v.stock<=?", a.number("maxStock")).and("p.status=cast(? as product_status)", a.text("status")).search(a.text("search"), "p.name", "vo.option_label", "v.sku"),
                "v.stock,p.name,v.id", a);
    }

    private static Map<String, Object> wanted(Wanted w) {
        var row = new LinkedHashMap<String, Object>();
        row.put("variantId", w.variantId()); row.put("productId", w.productId()); row.put("productName", w.productName()); row.put("productStatus", w.productStatus());
        row.put("optionLabel", w.variantLabel()); row.put("waiting", w.slots()); row.put("fullyPaid", w.fullyPaid());
        row.put("paidKobo", w.paidKobo()); row.put("outstandingKobo", w.outstandingKobo()); row.put("waitingSince", w.oldest());
        return row;
    }

    private static Object plans(Shop shop, Args a) {
        var plans = shop.rows("""
                select p.id,p.name,p.kind,p.active offered,p.all_products,p.grace_days,p.cancellation_fee_bps,
                  (select count(*) from orders o where o.payment_plan_id=p.id and o.status='part_paid') orders_being_paid,
                  (select count(*) from orders o where o.payment_plan_id=p.id and o.status='paid') orders_paid,
                  (select count(*) from orders o where o.payment_plan_id=p.id and o.status='cancelled') orders_cancelled
                from payment_plans p order by p.kind='full' desc,p.kind,p.name
                """);
        for (var p : plans) {
            p.put("payments", shop.rows("select percent_bps,days_after days_after_first_payment from payment_plan_steps where plan_id=? order by position", p.get("id")));
            if (!Boolean.TRUE.equals(p.get("allProducts")))
                p.put("products", shop.rows("select r.id,r.name from products r join payment_plan_products x on x.product_id=r.id where x.plan_id=? order by r.name", p.get("id")));
        }
        return plans;
    }

    private static final String STATE = "case when s.status<>'active' then s.status when " + TODAY + "<s.starts_on then 'scheduled' when " + TODAY + ">s.ends_on then 'ended' else 'live' end";

    private static Object sales(Shop shop, Args a) {
        // An ended sale may have been ended early, so its sales are counted by what was really sold below the normal price.
        var sales = shop.rows(new Sql("select s.id,s.name," + STATE + " state,s.starts_on,s.ends_on," + """
                (select count(distinct o.id) from orders o join order_items i on i.order_id=o.id where o.status in ('part_paid','paid') and i.list_price_kobo>i.unit_price_kobo
                    and (o.created_at at time zone 'Africa/Lagos')::date between s.starts_on and s.ends_on) orders_at_a_sale_price,
                  coalesce((select sum(i.quantity::bigint*(i.list_price_kobo-i.unit_price_kobo)) from orders o join order_items i on i.order_id=o.id where o.status in ('part_paid','paid') and i.list_price_kobo>i.unit_price_kobo
                    and (o.created_at at time zone 'Africa/Lagos')::date between s.starts_on and s.ends_on),0)::bigint discount_given_kobo from sales s where true""")
                .and(STATE + "=?", a.text("state")).then("order by s.starts_on desc,s.id limit 50"));
        for (var s : sales) s.put("discounts", shop.rows("""
                select p.name product,o.option_label option,l.name only_for_plan,r.percent_bps,r.amount_kobo amount_off_kobo from sale_rules r join products p on p.id=r.product_id
                left join variant_options o on o.variant_id=r.variant_id left join payment_plans l on l.id=r.plan_id where r.sale_id=? order by p.name,o.option_label limit 200
                """, s.get("id")));
        return sales;
    }

    private static Object reviews(Shop shop, Args a) {
        return shop.page(new Sql("select r.id,p.name product_name,p.slug product_slug,r.rating,r.body,r.author_name,jsonb_array_length(coalesce(r.photos,'[]')) photos,r.status,"
                + "upper(left(r.order_id,8)) order_number,r.created_at,r.moderated_at from product_reviews r join products p on p.id=r.product_id where true")
                .and("r.status=?", a.text("status")).and("r.rating<=?", a.number("maxRating")).search(a.text("product"), "p.name", "p.slug").between("r.created_at", a), "r.created_at desc,r.id", a);
    }

    private static Object waitlist(Shop shop, Args a) {
        var told = a.flag("told");
        return shop.page(new Sql("select p.name product_name,o.option_label,w.name" + shop.contacts("w.email,w.phone") + ",w.preferred_length,w.created_at joined_at,w.notified_at told_at,w.notify_status "
                + "from product_waitlist w join products p on p.id=w.product_id left join variant_options o on o.variant_id=w.variant_id where true")
                .when(told != null, Boolean.TRUE.equals(told) ? "w.notified_at is not null" : "w.notified_at is null").search(a.text("product"), "p.name", "p.slug"), "w.created_at desc,w.id", a);
    }
}
