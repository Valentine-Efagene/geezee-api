package com.geezee.api.plans.repository;

import com.geezee.api.persistence.JdbcSupport;
import com.geezee.api.plans.domain.PaymentPlan;
import com.geezee.api.plans.domain.PaymentPlan.Step;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class PlanRepository {
    private final JdbcSupport jdbc;

    public PlanRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    /** Paying in full comes first, then the oldest. */
    public List<PaymentPlan> all() {
        return jdbc.rows("select * from payment_plans order by (kind<>'full'),created_at,id", (r, n) -> plan(r));
    }

    public PaymentPlan find(String id) { return jdbc.one("select * from payment_plans where id=?", (r, n) -> plan(r), id); }

    public void save(PaymentPlan plan) {
        jdbc.update("""
                insert into payment_plans(id,name,kind,active,all_products,grace_days,cancellation_fee_bps) values (?,?,?,?,?,?,?)
                on conflict (id) do update set name=excluded.name,active=excluded.active,all_products=excluded.all_products,
                  grace_days=excluded.grace_days,cancellation_fee_bps=excluded.cancellation_fee_bps,updated_at=now()
                """, plan.id(), plan.name(), plan.kind(), plan.active(), plan.allProducts(), plan.graceDays(), plan.cancellationFeeBps());
        jdbc.update("delete from payment_plan_steps where plan_id=?", plan.id());
        for (int i = 0; i < plan.steps().size(); i++)
            jdbc.update("insert into payment_plan_steps(plan_id,position,percent_bps,days_after) values (?,?,?,?)",
                    plan.id(), i + 1, plan.steps().get(i).percentBps(), plan.steps().get(i).daysAfter());
        jdbc.update("delete from payment_plan_products where plan_id=?", plan.id());
        for (var product : plan.productIds())
            jdbc.update("insert into payment_plan_products(plan_id,product_id) values (?,?)", plan.id(), product);
    }

    public void delete(String id) { jdbc.update("delete from payment_plans where id=?", id); }

    public boolean nameTaken(String name, String exceptId) {
        return Boolean.TRUE.equals(jdbc.scalar("select exists(select 1 from payment_plans where lower(name)=lower(?) and id<>?)",
                Boolean.class, name, exceptId));
    }

    public boolean productExists(String id) {
        return Boolean.TRUE.equals(jdbc.scalar("select exists(select 1 from products where id=?)", Boolean.class, id));
    }

    private PaymentPlan plan(java.sql.ResultSet r) throws java.sql.SQLException {
        String id = r.getString("id");
        return new PaymentPlan(id, r.getString("name"), r.getString("kind"), r.getBoolean("active"), r.getBoolean("all_products"),
                r.getInt("grace_days"), r.getInt("cancellation_fee_bps"),
                jdbc.rows("select percent_bps,days_after from payment_plan_steps where plan_id=? order by position",
                        (s, n) -> new Step(s.getInt("percent_bps"), s.getInt("days_after")), id),
                jdbc.rows("select product_id from payment_plan_products where plan_id=? order by product_id", (s, n) -> s.getString("product_id"), id));
    }
}
