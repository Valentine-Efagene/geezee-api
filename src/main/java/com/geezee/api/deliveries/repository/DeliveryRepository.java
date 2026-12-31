package com.geezee.api.deliveries.repository;

import com.geezee.api.deliveries.domain.DeliveryRows.*;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.persistence.JdbcSupport;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
public class DeliveryRepository {
    /** Paid orders the customer does not have yet, leaving out those cancelled, refunded in full or waiting for stock. */
    private static final String TO_FULFIL = """
            o.status='paid' and (d.status is null or d.status not in ('delivered','picked_up')) and o.total_kobo >
              (select coalesce(sum(product_refund_kobo+shipping_refund_kobo),0) from order_refunds
                where order_id=o.id and status='processed')
              and coalesce(c.status,'')<>'approved'
              and not exists(select 1 from order_items w where w.order_id=o.id and w.allocated_at is null)
            """;
    /** Paid for and in the shop. */
    private static final String READY = "greatest(coalesce(o.paid_at,o.updated_at),(select max(w.allocated_at) from order_items w where w.order_id=o.id and o.plan_kind='preorder'))";
    private final JdbcSupport jdbc;

    public DeliveryRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public Delivery find(String orderId) {
        return jdbc.one("select * from order_deliveries where order_id=?", (r, n) -> new Delivery(status(r),
                new Courier(r.getString("rider_name"), r.getString("rider_phone"), r.getString("company"),
                        r.getString("tracking_number"))), orderId);
    }

    public List<Event> events(String orderId) {
        return jdbc.rows("select status,note,created_at,reason,correction,retry_on from order_delivery_events where order_id=? order by created_at desc",
                (r, n) -> new Event(status(r), r.getString("note"), JdbcSupport.instant(r, "created_at"), r.getString("reason"),
                        r.getBoolean("correction"), r.getObject("retry_on", LocalDate.class)), orderId);
    }

    public void save(String orderId, DeliveryStatus status, Courier courier) {
        jdbc.update("""
                insert into order_deliveries(order_id,status,rider_name,rider_phone,company,tracking_number)
                values (?,cast(? as delivery_status),?,?,?,?)
                on conflict (order_id) do update set status=excluded.status,rider_name=excluded.rider_name,
                  rider_phone=excluded.rider_phone,company=excluded.company,tracking_number=excluded.tracking_number,updated_at=now()
                """, orderId, status.code(), courier.riderName(), courier.riderPhone(), courier.company(), courier.trackingNumber());
    }

    public Handoff handoff(String orderId) {
        return jdbc.one("""
                select delivery_code,rider_handoff_token_hash,handoff_confirm_attempts,rider_link_issued_at,rider_link_opened_at,rider_confirmed_at
                from order_deliveries where order_id=?
                """, (r, n) -> new Handoff(r.getString("delivery_code"), r.getString("rider_handoff_token_hash"),
                r.getInt("handoff_confirm_attempts"), JdbcSupport.instant(r, "rider_link_issued_at"),
                JdbcSupport.instant(r, "rider_link_opened_at"), JdbcSupport.instant(r, "rider_confirmed_at")), orderId);
    }

    /** Ends any earlier link. */
    public void saveHandoff(String orderId, String deliveryCode, String tokenHash) {
        jdbc.update("""
                update order_deliveries set delivery_code=?,rider_handoff_token_hash=?,handoff_confirm_attempts=0,
                  rider_link_issued_at=now(),rider_link_opened_at=null,rider_confirmed_at=null,updated_at=now()
                where order_id=?
                """, deliveryCode, tokenHash, orderId);
    }

    /** Keeps the customer's code for the next link. */
    public void revokeRiderLink(String orderId) {
        jdbc.update("""
                update order_deliveries set rider_handoff_token_hash=null,rider_link_issued_at=null,rider_link_opened_at=null,updated_at=now()
                where order_id=?
                """, orderId);
    }

    public void riderLinkOpened(String tokenHash) {
        jdbc.update("update order_deliveries set rider_link_opened_at=now() where rider_handoff_token_hash=? and rider_link_opened_at is null", tokenHash);
    }

    /** The link stays, to show the rider that it worked. */
    public void riderConfirmed(String orderId) {
        jdbc.update("update order_deliveries set delivery_code=null,rider_confirmed_at=now(),updated_at=now() where order_id=?", orderId);
    }

    public String orderIdForTokenHash(String tokenHash) {
        return jdbc.scalar("select order_id from order_deliveries where rider_handoff_token_hash=? limit 1",
                String.class, tokenHash);
    }

    public int incrementHandoffAttempts(String orderId) {
        return jdbc.update("""
                update order_deliveries set handoff_confirm_attempts=handoff_confirm_attempts+1,updated_at=now()
                where order_id=?
                """, orderId);
    }

    public void clearHandoff(String orderId) {
        jdbc.update("""
                update order_deliveries set delivery_code=null,rider_handoff_token_hash=null,handoff_confirm_attempts=0,
                  rider_link_issued_at=null,rider_link_opened_at=null,rider_confirmed_at=null,updated_at=now()
                where order_id=?
                """, orderId);
    }

    public void addEvent(String orderId, Update update, boolean correction, String userId) {
        jdbc.update("""
                insert into order_delivery_events(id,order_id,status,note,recorded_by_user_id,reason,correction,retry_on)
                values (?,?,cast(? as delivery_status),?,?,?,?,?)
                """, UUID.randomUUID().toString(), orderId, update.status().code(), update.note(), userId, update.reason(), correction, update.retryOn());
    }

    public long countToFulfil() {
        return jdbc.scalar("select count(*) from orders o left join order_deliveries d on d.order_id=o.id left join order_cancellations c on c.order_id=o.id where " + TO_FULFIL,
                Long.class);
    }

    /** Longest-waiting first. */
    public List<Listed> toFulfil() { return list(TO_FULFIL + " order by " + READY + " limit 200"); }

    public List<Listed> fulfilled() { return list("d.status in ('delivered','picked_up') order by d.updated_at desc limit 200"); }

    private List<Listed> list(String condition) {
        return jdbc.rows("""
                select o.id,o.customer_name,o.customer_phone,o.pickup,l.city,l.state,l.address,%s paid_at,
                  d.status,d.rider_name,d.rider_phone,d.company,coalesce(c.status,'')='requested' cancellation_requested
                from orders o left join locations l on l.id=o.delivery_location_id
                  left join order_deliveries d on d.order_id=o.id left join order_cancellations c on c.order_id=o.id
                where
                """.formatted(READY) + condition, (r, n) -> new Listed(r.getString("id"), r.getString("customer_name"),
                r.getString("customer_phone"), r.getBoolean("pickup"), r.getString("city"), r.getString("state"), r.getString("address"),
                JdbcSupport.instant(r, "paid_at"), status(r), r.getString("rider_name"), r.getString("rider_phone"),
                r.getString("company"), r.getBoolean("cancellation_requested")));
    }

    private static DeliveryStatus status(ResultSet r) throws SQLException {
        String code = r.getString("status");
        return code == null ? null : DeliveryStatus.of(code);
    }
}
