package com.geezee.api.health.service;

import com.geezee.api.health.repository.HealthRepository;
import com.geezee.api.health.web.HealthResponseTypes.*;
import java.sql.SQLException;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class HealthService {
    private static final Checks EMPTY = new Checks(null);
    private final HealthRepository health;
    public HealthService(HealthRepository health) { this.health = health; }

    public HealthResponse live() { return new HealthResponse("ok", EMPTY, EMPTY, EMPTY); }

    public HealthResponse ready() {
        try {
            health.checkDatabase();
            var details = new Checks(new Database("up", null));
            return new HealthResponse("ok", details, EMPTY, details);
        } catch (SQLException e) {
            var details = new Checks(new Database("down", Objects.requireNonNull(e.getMessage())));
            return new HealthResponse("error", EMPTY, details, details);
        }
    }
}
