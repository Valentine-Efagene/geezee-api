package com.geezee.api.plans.web;

import com.geezee.api.plans.domain.PaymentPlan;
import com.geezee.api.plans.service.PlanService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/payment-plans")
class AdminPlansController {
    private final PlanService plans;
    AdminPlansController(PlanService plans) { this.plans = plans; }

    @GetMapping List<PaymentPlan> all() { return plans.all(); }
    @GetMapping("/{id}") PaymentPlan one(@PathVariable String id) { return plans.get(id); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) PaymentPlan create(@Valid @RequestBody PlanRequest body) { return plans.create(body.plan()); }
    @PutMapping("/{id}") PaymentPlan update(@PathVariable String id, @Valid @RequestBody PlanRequest body) { return plans.update(id, body.plan()); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@PathVariable String id) { plans.delete(id); }
}
