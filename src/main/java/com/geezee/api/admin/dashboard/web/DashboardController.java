package com.geezee.api.admin.dashboard.web;

import com.geezee.api.admin.dashboard.service.DashboardService;
import com.geezee.api.admin.dashboard.web.DashboardResponses.Snapshot;
import org.springframework.web.bind.annotation.*;

@RestController
class DashboardController {
    private final DashboardService dashboard;
    DashboardController(DashboardService dashboard) { this.dashboard = dashboard; }

    @GetMapping("/admin/dashboard")
    Snapshot snapshot() { return dashboard.snapshot(); }
}
