package com.geezee.api.orders.repository;

import com.geezee.api.orders.domain.OrderRows.Installment;
import com.geezee.api.orders.domain.OrderRows.OrderPayment;
import com.geezee.api.persistence.JdbcSupport;
import com.geezee.api.plans.domain.Schedule;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Repository;

/** What each order owes and when, and every payment made on it. */
@Repository
public class OrderPaymentRepository {
    /** The day it is at the shop. */
    public static final String TODAY = "(now() at time zone 'Africa/Lagos')::date";
    /** A payment of order o is later than its plan allows. */
    public static final String PAST_GRACE = "exists(select 1 from order_installments g where g.order_id=o.id and g.paid_at is null and g.due_on+o.plan_grace_days<"
            + TODAY + ")";
    private static final String ADOPT = """
            insert into order_payments(id,order_id,reference,amount_kobo,paystack_transaction_id,paystack_fee_kobo,paid_at,created_at)
            select o.id,o.id,coalesce(nullif(trim(o.paystack_reference),''),o.id),o.total_kobo,nullif(trim(o.paystack_transaction_id),''),
              o.paystack_fee_kobo,coalesce(o.paid_at,o.updated_at),o.created_at from orders o
            where o.status='paid' and o.plan_kind='full' and o.total_kobo>0 and not exists(select 1 from order_payments p where p.order_id=o.id)
            """;
    private final JdbcSupport jdbc;

    public OrderPaymentRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    /** Orders paid through the previous version of the API, while a deploy was under way, have no payment row yet. */
    public void adopt() { jdbc.update(ADOPT + " on conflict do nothing"); }

    /** Payments that went through, newest first. */
    public List<OrderPayment> paid(String orderId) {
        jdbc.update(ADOPT + " and o.id=? on conflict do nothing", orderId);
        return jdbc.rows("select * from order_payments where order_id=? and paid_at is not null order by paid_at desc,created_at desc,id",
                OrderPaymentRepository::payment, orderId);
    }

    public int paidTotal(String orderId) { return paid(orderId).stream().mapToInt(OrderPayment::amountKobo).sum(); }

    public OrderPayment byReference(String reference) {
        return jdbc.one("select * from order_payments where reference=?", OrderPaymentRepository::payment, reference);
    }

    public boolean knownTransaction(String transaction) {
        return Boolean.TRUE.equals(jdbc.scalar("select exists(select 1 from order_payments where paystack_transaction_id=?)", Boolean.class, transaction));
    }

    public void open(String id, String orderId, String reference, int amount) {
        jdbc.update("insert into order_payments(id,order_id,reference,amount_kobo) values (?,?,?,?)", id, orderId, reference, amount);
    }

    /** For an order paid in full. Its payment has the order's id. */
    public void paidInFull(String orderId, String reference, int amount, String transaction) {
        jdbc.update("""
                insert into order_payments(id,order_id,reference,amount_kobo,paystack_transaction_id,paid_at) values (?,?,?,?,?,now())
                """, orderId, orderId, reference, amount, transaction);
    }

    public void markPaid(String id, String transaction) {
        jdbc.update("update order_payments set paystack_transaction_id=?,paid_at=now() where id=?", transaction, id);
    }

    public List<OrderPayment> withoutFee(int limit) {
        adopt();
        return jdbc.rows("""
                select * from order_payments where paid_at is not null and paystack_fee_kobo is null and paystack_transaction_id is not null
                order by paid_at limit ?
                """, OrderPaymentRepository::payment, limit);
    }

    // --- Installments -----------------------------------------------------------------------------------------

    public void schedule(String orderId, List<Schedule.Payment> payments) {
        for (var p : payments)
            jdbc.update("insert into order_installments(order_id,position,amount_kobo,days_after) values (?,?,?,?)",
                    orderId, p.position(), p.amountKobo(), p.daysAfter());
    }

    public List<Installment> installments(String orderId) {
        return jdbc.rows("select position,amount_kobo,days_after,due_on,paid_at from order_installments where order_id=? order by position",
                (r, n) -> new Installment(r.getInt("position"), r.getInt("amount_kobo"), r.getInt("days_after"),
                        r.getObject("due_on", LocalDate.class), JdbcSupport.instant(r, "paid_at")), orderId);
    }

    /** Counts the due dates from today, the day of the first payment. */
    public void startSchedule(String orderId) {
        jdbc.update("update order_installments set due_on=" + TODAY + "+days_after where order_id=?", orderId);
    }

    /** Ticks off the earliest installments that {@code paid} is enough for. */
    public void cover(String orderId, int paid) {
        jdbc.update("""
                update order_installments i set paid_at=now() where i.order_id=? and i.paid_at is null
                  and (select sum(e.amount_kobo) from order_installments e where e.order_id=i.order_id and e.position<=i.position)<=?
                """, orderId, paid);
    }

    public boolean pastGrace(String orderId) {
        return Boolean.TRUE.equals(jdbc.scalar("select " + PAST_GRACE + " from orders o where o.id=? and o.status='part_paid'", Boolean.class, orderId));
    }

    public LocalDate today() { return jdbc.scalar("select " + TODAY, LocalDate.class); }

    public record Reminder(String orderId, int position, int stage) {}

    /**
     * Takes the reminders that are due, so no other request sends them too. An order that is being cancelled gets none.
     * Stage 1 is up to 3 days before, 2 is on the day and 3 is once it is late. A stage that was missed is skipped.
     */
    public List<Reminder> takeReminders(int limit) {
        return jdbc.rows("""
                with due as (
                  select i.order_id,i.position,case when i.due_on<%1$s then 3 when i.due_on=%1$s then 2 else 1 end stage
                  from order_installments i join orders o on o.id=i.order_id
                  where i.paid_at is null and i.due_on<=%1$s+3 and o.status='part_paid'
                    and i.reminded<case when i.due_on<%1$s then 3 when i.due_on=%1$s then 2 else 1 end
                    and not exists(select 1 from order_cancellations c where c.order_id=o.id and c.status='requested')
                  order by i.due_on limit ? for update of i skip locked)
                update order_installments i set reminded=due.stage from due where i.order_id=due.order_id and i.position=due.position
                returning i.order_id,i.position,due.stage
                """.formatted(TODAY), (r, n) -> new Reminder(r.getString("order_id"), r.getInt("position"), r.getInt("stage")), limit);
    }

    private static OrderPayment payment(ResultSet r, int n) throws SQLException {
        return new OrderPayment(r.getString("id"), r.getString("order_id"), r.getString("reference"), r.getInt("amount_kobo"),
                r.getString("paystack_transaction_id"), r.getObject("paystack_fee_kobo", Integer.class), JdbcSupport.instant(r, "paid_at"),
                JdbcSupport.instant(r, "created_at"));
    }
}
