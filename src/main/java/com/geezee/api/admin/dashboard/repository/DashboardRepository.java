package com.geezee.api.admin.dashboard.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.admin.dashboard.domain.DashboardRows.*;
import java.util.List;

@Repository
public class DashboardRepository {
    private final JdbcSupport jdbc;

    public DashboardRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public Stats stats() {
        return jdbc.one("""
                select count(*) filter (where status='paid' and paid_at >=
                    (date_trunc('day',now() at time zone 'Africa/Lagos') at time zone 'Africa/Lagos')
                    and paid_at < ((date_trunc('day',now() at time zone 'Africa/Lagos')+interval '1 day') at time zone 'Africa/Lagos')) paid_order_count,
                    coalesce(sum(total_kobo) filter (where status='paid' and paid_at >=
                    (date_trunc('day',now() at time zone 'Africa/Lagos') at time zone 'Africa/Lagos')
                    and paid_at < ((date_trunc('day',now() at time zone 'Africa/Lagos')+interval '1 day') at time zone 'Africa/Lagos')),0) net_revenue_kobo,
                    count(*) filter (where status='placed') count,
                    coalesce(sum(total_kobo) filter (where status='placed'),0) total_kobo from orders
                """, (r, n) -> new Stats(r.getLong("paid_order_count"), r.getLong("net_revenue_kobo"),
                r.getLong("count"), r.getLong("total_kobo")));
    }

    public List<LowStock> lowStock() {
        return jdbc.rows("""
                select v.id variant_id,v.product_id,v.sku,o.option_label label,v.stock,p.name product_name from product_variants v
                join products p on p.id=v.product_id join variant_options o on o.variant_id=v.id where v.stock<=2 order by v.stock,p.name limit 12
                """, (r, n) -> new LowStock(r.getString("variant_id"), r.getString("product_id"), r.getString("sku"),
                r.getString("label"), r.getInt("stock"), r.getString("product_name")));
    }

    public List<RecentOrder> recentOrders() {
        return jdbc.rows("""
                select o.id,o.status,o.customer_name,o.total_kobo,o.created_at,l.city,l.state,o.pickup,d.status delivery_status from orders o
                left join locations l on l.id=o.delivery_location_id
                left join order_deliveries d on d.order_id=o.id order by o.created_at desc limit 15
                """, (r, n) -> new RecentOrder(r.getString("id"), r.getString("status"),
                r.getString("customer_name"), r.getInt("total_kobo"), JdbcSupport.instant(r, "created_at"),
                r.getString("city"), r.getString("state"), r.getBoolean("pickup"),
                r.getString("delivery_status")));
    }

    public List<Item> items(String id) {
        return jdbc.rows("select product_name,variant_label,quantity from order_items where order_id=?",
                (r, n) -> new Item(r.getString("product_name"), r.getString("variant_label"), r.getInt("quantity")), id);
    }

    public List<TopProduct> topProducts() {
        return jdbc.rows("""
                select i.product_name,sum(i.quantity) units_sold,sum(i.quantity::bigint*i.unit_price_kobo) revenue_kobo
                from order_items i join orders o on o.id=i.order_id where o.status='paid'
                  and o.paid_at >= (date_trunc('month',now() at time zone 'Africa/Lagos') at time zone 'Africa/Lagos')
                group by i.product_name order by revenue_kobo desc limit 5
                """, (r, n) -> new TopProduct(r.getString("product_name"), r.getLong("units_sold"),
                r.getBigDecimal("revenue_kobo")));
    }
}
