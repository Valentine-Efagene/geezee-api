package com.geezee.api.plans.service;

import com.geezee.api.plans.domain.PaymentPlan;
import com.geezee.api.plans.repository.PlanRepository;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.NotFoundException;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlanService {
    private static final int ALL = 10_000;
    private final PlanRepository plans;

    public PlanService(PlanRepository plans) { this.plans = plans; }

    public List<PaymentPlan> all() { return plans.all(); }

    public PaymentPlan get(String id) {
        var plan = plans.find(id);
        if (plan == null) throw new NotFoundException("Payment plan not found");
        return plan;
    }

    @Transactional
    public PaymentPlan create(PaymentPlan input) { return save(input, UUID.randomUUID().toString()); }

    /** Orders keep the terms they were placed with. The kind is fixed, because what a plan is offered for depends on it. */
    @Transactional
    public PaymentPlan update(String id, PaymentPlan input) {
        var before = editable(id);
        if (!before.kind().equals(input.kind())) throw new BadRequestException("The kind of a plan cannot be changed. Create another plan instead");
        return save(input, id);
    }

    @Transactional
    public void delete(String id) {
        editable(id);
        plans.delete(id);
    }

    private PaymentPlan editable(String id) {
        var plan = get(id);
        if (plan.full()) throw new BadRequestException("Paying in full is always available, so this plan cannot be changed");
        return plan;
    }

    private PaymentPlan save(PaymentPlan p, String id) {
        if (p.full()) throw new BadRequestException("There is already a plan for paying in full");
        check(p);
        if (plans.nameTaken(p.name(), id)) throw new ApiStatusException(HttpStatus.CONFLICT, "Another plan has this name");
        if (!p.allProducts() && p.productIds().isEmpty()) throw new BadRequestException("Choose at least one product");
        for (var product : p.productIds())
            if (!plans.productExists(product)) throw new BadRequestException("One of the products no longer exists");
        plans.save(new PaymentPlan(id, p.name(), p.kind(), p.active(), p.allProducts(), p.graceDays(), p.cancellationFeeBps(), p.steps(),
                p.allProducts() ? List.of() : p.productIds().stream().distinct().toList()));
        return get(id);
    }

    static void check(PaymentPlan p) {
        var steps = p.steps();
        // A pre-order may be paid for all at once. An installment plan that is would just be paying in full.
        if (steps.size() < 2 && !PaymentPlan.PREORDER.equals(p.kind())) throw new BadRequestException("Add at least one payment after the down payment");
        if (steps.isEmpty()) throw new BadRequestException("Add the first payment");
        if (steps.get(0).daysAfter() != 0) throw new BadRequestException("The first payment is due at checkout");
        for (int i = 1; i < steps.size(); i++)
            if (steps.get(i).daysAfter() <= steps.get(i - 1).daysAfter())
                throw new BadRequestException("Each payment must be due after the one before it");
        int total = steps.stream().mapToInt(PaymentPlan.Step::percentBps).sum();
        if (total != ALL) throw new BadRequestException("The payments add up to " + percent(total) + "%. They must add up to 100%");
    }

    /** The plan for an order, or an explanation for the shopper when it is not offered for these products any more. */
    public PaymentPlan require(String id, Collection<String> products) {
        var plan = plans.find(id == null || id.isBlank() ? PaymentPlan.FULL : id);
        if (plan == null || !plan.active() || !plan.covers(products))
            throw new ApiStatusException(HttpStatus.CONFLICT, "This payment plan is no longer available. Choose another", "PLAN_UNAVAILABLE");
        return plan;
    }

    public static String percent(int bps) { return BigDecimal.valueOf(bps, 2).stripTrailingZeros().toPlainString(); }
}
