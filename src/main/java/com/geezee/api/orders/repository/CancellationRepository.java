package com.geezee.api.orders.repository;

import com.geezee.api.orders.domain.Cancellation;
import com.geezee.api.persistence.JdbcSupport;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class CancellationRepository {
    public record Open(String orderId, String customerName, int totalKobo, String reason, Instant requestedAt) {}

    private final JdbcSupport jdbc;

    public CancellationRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public Cancellation find(String orderId) {
        return jdbc.one("""
                select c.*,u.email decided_by from order_cancellations c left join users u on u.id=c.decided_by_user_id where c.order_id=?
                """, CancellationRepository::row, orderId);
    }

    /** False when this order already has one. */
    public boolean request(String orderId, String reason) {
        return jdbc.update("insert into order_cancellations(order_id,reason) values (?,?) on conflict (order_id) do nothing",
                orderId, reason) == 1;
    }

    /** The shop starts cancelling a paid order. False when the customer's own request is open, or it is already cancelled. */
    public boolean startByShop(String orderId, String reason, String userId) {
        return jdbc.update("""
                insert into order_cancellations(order_id,shop_reason,decided_by_user_id) values (?,?,?)
                on conflict (order_id) do update set status='requested',shop_reason=excluded.shop_reason,decided_by_user_id=excluded.decided_by_user_id
                  where order_cancellations.status='declined'
                """, orderId, reason, userId) == 1;
    }

    /** The refund could not be sent, so the order goes on. A request declined earlier goes back to declined. */
    public void dropByShop(String orderId) {
        jdbc.update("delete from order_cancellations where order_id=? and status='requested' and shop_reason is not null and decided_at is null", orderId);
        jdbc.update("update order_cancellations set status='declined',shop_reason=null where order_id=? and status='requested' and shop_reason is not null", orderId);
    }

    /** A payment came in after it was cancelled, so the shop has to send that back too. */
    public void reopen(String orderId) {
        jdbc.update("update order_cancellations set status='requested',decided_at=null where order_id=? and status='approved'", orderId);
    }

    public void unpaidByShop(String orderId, String reason, String note, String userId) {
        jdbc.update("""
                insert into order_cancellations(order_id,status,shop_reason,note,decided_by_user_id,decided_at) values (?,'approved',?,?,?,now())
                """, orderId, reason, note, userId);
    }

    /** False when someone has already decided it. */
    public boolean decide(String orderId, String status, String note, String userId) {
        return jdbc.update("""
                update order_cancellations set status=?,note=?,decided_by_user_id=?,decided_at=now()
                where order_id=? and status='requested'
                """, status, note, userId, orderId) == 1;
    }

    /** Longest-waiting first. */
    public List<Open> open() {
        return jdbc.rows("""
                select c.order_id,coalesce(c.shop_reason,c.reason) reason,c.requested_at,o.customer_name,o.total_kobo from order_cancellations c
                join orders o on o.id=c.order_id where c.status='requested' order by c.requested_at limit 100
                """, (r, n) -> new Open(r.getString("order_id"), r.getString("customer_name"), r.getInt("total_kobo"),
                r.getString("reason"), JdbcSupport.instant(r, "requested_at")));
    }

    private static Cancellation row(ResultSet r, int n) throws SQLException {
        return new Cancellation(r.getString("order_id"), r.getString("status"), r.getString("reason"), r.getString("note"),
                JdbcSupport.instant(r, "requested_at"), JdbcSupport.instant(r, "decided_at"),
                r.getString("shop_reason"), r.getString("decided_by"));
    }
}
