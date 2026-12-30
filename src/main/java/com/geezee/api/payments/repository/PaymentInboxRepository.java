package com.geezee.api.payments.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentInboxRepository {
    private final JdbcSupport jdbc;

    public PaymentInboxRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public boolean seen(String event) {
        return jdbc.scalar("select event_key from payment_webhook_inbox where event_key=?", String.class, event) != null;
    }

    public void record(String event) {
        jdbc.update("insert into payment_webhook_inbox(event_key) values (?) on conflict do nothing", event);
    }
}
