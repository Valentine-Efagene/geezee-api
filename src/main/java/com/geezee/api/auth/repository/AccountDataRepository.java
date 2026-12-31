package com.geezee.api.auth.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;

/** Everything the shop holds about one customer: to hand over, or to erase. */
@Repository
public class AccountDataRepository {
    private final JdbcSupport jdbc;
    public AccountDataRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public JsonNode export(String userId) {
        return jdbc.one("""
                select jsonb_build_object(
                  'exportedAt', now(),
                  'profile', jsonb_build_object('email',u.email,'name',u.name,'phone',u.phone,'createdAt',u.created_at,
                    'emailConfirmedAt',u.email_verified_at,'twoStepSignIn',u.totp_enabled_at is not null,'googleLinked',u.google_subject is not null),
                  'addresses', (select coalesce(jsonb_agg(to_jsonb(a) - 'user_id' order by a.created_at),'[]') from customer_addresses a where a.user_id=u.id),
                  'orders', (select coalesce(jsonb_agg(jsonb_build_object(
                      'orderNumber',upper(left(o.id,8)),'status',o.status,'createdAt',o.created_at,'paidAt',o.paid_at,
                      'name',o.customer_name,'email',o.customer_email,'phone',o.customer_phone,'pickup',o.pickup,
                      'deliveryAddress',(select to_jsonb(l) - 'id' from locations l where l.id=o.delivery_location_id),
                      'subtotalKobo',o.subtotal_kobo,'deliveryFeeKobo',o.delivery_fee_kobo,'totalKobo',o.total_kobo,
                      'items',(select jsonb_agg(jsonb_build_object('product',i.product_name,'option',i.variant_label,'quantity',i.quantity,
                          'unitPriceKobo',i.unit_price_kobo)) from order_items i where i.order_id=o.id),
                      'paymentPlan',o.plan_name,'payments',(select coalesce(jsonb_agg(jsonb_build_object('amountKobo',y.amount_kobo,'paidAt',y.paid_at)
                          order by y.paid_at),'[]') from order_payments y where y.order_id=o.id and y.paid_at is not null),
                      'refunds',(select coalesce(jsonb_agg(jsonb_build_object('amountKobo',r.product_refund_kobo+r.shipping_refund_kobo,'createdAt',r.created_at)),'[]')
                          from order_refunds r where r.order_id=o.id)) order by o.created_at),'[]') from orders o where o.user_id=u.id),
                  'reviews', (select coalesce(jsonb_agg(jsonb_build_object('product',p.name,'rating',v.rating,'review',v.body,'photos',v.photos,
                      'status',v.status,'createdAt',v.created_at)),'[]') from product_reviews v join products p on p.id=v.product_id
                      join orders o on o.id=v.order_id where o.user_id=u.id),
                  'wishlist', (select coalesce(jsonb_agg(p.name),'[]') from wishlist_items w join products p on p.id=w.product_id where w.user_id=u.id),
                  'waitlists', (select coalesce(jsonb_agg(jsonb_build_object('product',p.name,'name',w.name,'phone',w.phone,
                      'preferredLength',w.preferred_length,'createdAt',w.created_at)),'[]')
                      from product_waitlist w join products p on p.id=w.product_id where lower(w.email)=u.email and u.email_verified_at is not null)
                ) as data from users u where u.id=?
                """, (r, n) -> jdbc.readJson(r, "data"), userId);
    }

    /** Orders stay, without the link to the account: tax records and parcels on their way need them. The rest cascades. */
    public void erase(String userId, String email, boolean ownsAddress) {
        jdbc.update("delete from product_reviews where order_id in (select id from orders where user_id=?)", userId);
        if (ownsAddress) jdbc.update("delete from product_waitlist where lower(email)=?", email);
        jdbc.update("delete from refresh_tokens where user_id=?", userId);
        jdbc.update("delete from users where id=?", userId);
    }
}
