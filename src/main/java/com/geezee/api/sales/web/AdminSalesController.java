package com.geezee.api.sales.web;

import com.geezee.api.sales.domain.Sale;
import com.geezee.api.sales.repository.SaleRepository.Product;
import com.geezee.api.sales.service.SaleService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/sales")
class AdminSalesController {
    private final SaleService sales;
    AdminSalesController(SaleService sales) { this.sales = sales; }

    /** {@code state} is draft, scheduled, live or ended. */
    record SaleView(String id, String name, String startsOn, String endsOn, String state, List<Sale.Rule> rules) {}

    @GetMapping List<SaleView> all() { return sales.all().stream().map(this::view).toList(); }
    @GetMapping("/products") List<Product> products() { return sales.products(); }
    @GetMapping("/{id}") SaleView one(@PathVariable String id) { return view(sales.get(id)); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) SaleView create(@Valid @RequestBody SaleRequest body) { return view(sales.create(body.sale())); }
    @PutMapping("/{id}") SaleView update(@PathVariable String id, @Valid @RequestBody SaleRequest body) { return view(sales.update(id, body.sale())); }
    @PostMapping("/{id}/activate") SaleView activate(@PathVariable String id) { return view(sales.activate(id)); }
    @PostMapping("/{id}/end") SaleView end(@PathVariable String id) { return view(sales.end(id)); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@PathVariable String id) { sales.delete(id); }

    private SaleView view(Sale s) { return new SaleView(s.id(), s.name(), s.startsOn().toString(), s.endsOn().toString(), s.state(sales.today()), s.rules()); }
}
