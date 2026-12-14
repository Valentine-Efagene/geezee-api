package com.geezee.api.health.web;

import com.geezee.api.health.service.HealthService;
import com.geezee.api.health.web.HealthResponseTypes.HealthResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Matches the Nest Terminus response shape used by storefront and uptime checks. */
@RestController
@RequestMapping("/health")
public class HealthController {
    private final HealthService health;
    public HealthController(HealthService health) { this.health = health; }

    @GetMapping("live")
    public HealthResponse live() { return health.live(); }

    @GetMapping("ready")
    public ResponseEntity<HealthResponse> ready() {
        var response = health.ready();
        return ResponseEntity.status("ok".equals(response.status()) ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(response);
    }
}
