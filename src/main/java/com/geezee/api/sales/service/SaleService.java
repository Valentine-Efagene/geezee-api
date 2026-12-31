package com.geezee.api.sales.service;

import com.geezee.api.plans.domain.PaymentPlan;
import com.geezee.api.plans.service.PlanService;
import com.geezee.api.sales.domain.Sale;
import com.geezee.api.sales.domain.Sale.Rule;
import com.geezee.api.sales.repository.SaleRepository;
import com.geezee.api.sales.repository.SaleRepository.Product;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.NotFoundException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Prices themselves are worked out in the database: see {@code variant_price_kobo}. */
@Service
public class SaleService {
    private final SaleRepository sales;
    private final PlanService plans;

    public SaleService(SaleRepository sales, PlanService plans) { this.sales = sales; this.plans = plans; }

    public LocalDate today() { return sales.today(); }

    public List<Sale> all() { return sales.all(); }

    public List<Product> products() { return sales.products(); }

    public Sale get(String id) { return found(sales.find(id)); }

    /** A new sale is a draft until it is activated. */
    @Transactional
    public Sale create(Sale input) { return save(input, UUID.randomUUID().toString(), Sale.DRAFT); }

    /** Orders keep the price they were placed at. */
    @Transactional
    public Sale update(String id, Sale input) {
        var before = found(sales.lock(id));
        if (Sale.ENDED.equals(before.state(today()))) throw new BadRequestException("This sale is over. Create another one instead");
        return save(input, id, before.status());
    }

    /** It then starts and ends on its own days. */
    @Transactional
    public Sale activate(String id) {
        var sale = found(sales.lock(id));
        if (Sale.ENDED.equals(sale.state(today()))) throw new BadRequestException("This sale is over. Create another one instead");
        check(sale, true);
        try { sales.setStatus(id, Sale.ACTIVE); }
        catch (DataIntegrityViolationException another) { throw overlap("Another sale"); }
        return get(id);
    }

    @Transactional
    public Sale end(String id) {
        if (!Sale.ACTIVE.equals(found(sales.lock(id)).status())) throw new BadRequestException("This sale is not running");
        sales.setStatus(id, Sale.ENDED);
        return get(id);
    }

    @Transactional
    public void delete(String id) {
        if (!Sale.DRAFT.equals(found(sales.lock(id)).status())) throw new BadRequestException("Only a draft can be deleted. End the sale instead");
        sales.delete(id);
    }

    private Sale save(Sale input, String id, String status) {
        var sale = new Sale(id, input.name(), input.startsOn(), input.endsOn(), status, input.rules());
        check(sale, Sale.ACTIVE.equals(status));
        try { sales.save(sale); }
        catch (DataIntegrityViolationException another) { throw overlap("Another sale"); }
        return get(id);
    }

    private void check(Sale sale, boolean active) {
        if (sale.endsOn().isBefore(sale.startsOn())) throw new BadRequestException("The last day must be on or after the first day");
        var products = sales.products().stream().collect(Collectors.toMap(Product::id, Function.identity()));
        var known = plans.all().stream().map(PaymentPlan::id).collect(Collectors.toSet());
        var seen = new HashSet<String>();
        for (var rule : sale.rules()) check(rule, products.get(rule.productId()), known.contains(rule.planId()), seen);
        if (!active) return;
        if (sale.rules().isEmpty()) throw new BadRequestException("Add at least one discount first");
        if (sale.endsOn().isBefore(today())) throw new BadRequestException("The last day has passed. Choose a later one");
        var other = sales.overlapping(sale);
        if (other != null) throw overlap("“" + other.name() + "”");
    }

    private static void check(Rule rule, Product product, boolean knownPlan, HashSet<String> seen) {
        if (product == null) throw new BadRequestException("One of the products no longer exists, or has no price");
        if (rule.planId() != null && !knownPlan) throw new BadRequestException("One of the payment plans no longer exists");
        var options = product.options().stream().filter(o -> rule.variantId() == null || o.id().equals(rule.variantId())).toList();
        if (options.isEmpty()) throw new BadRequestException("An option of " + product.name() + " no longer exists");
        if ((rule.percentBps() == null) == (rule.amountKobo() == null))
            throw new BadRequestException("Take either a percentage or an amount off " + product.name());
        if (!seen.add(rule.productId() + "|" + rule.variantId() + "|" + rule.planId()))
            throw new BadRequestException(product.name() + " has two discounts for the same thing");
        for (var option : options)
            if (rule.amountKobo() != null && rule.amountKobo() >= option.priceKobo())
                throw new BadRequestException("The discount on " + product.name() + ", " + option.label() + ", is as much as its price");
    }

    private static ApiStatusException overlap(String name) {
        return new ApiStatusException(HttpStatus.CONFLICT, name + " is on during those days. Only one sale can run at a time");
    }

    private static Sale found(Sale sale) {
        if (sale == null) throw new NotFoundException("Sale not found");
        return sale;
    }
}
