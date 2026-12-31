package com.geezee.api.plans.web;

import com.geezee.api.plans.domain.PaymentPlan;
import com.geezee.api.web.RequestFields.Int;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

/** Percentages are in hundredths of a percent, so 2550 is 25.5%. */
public record PlanRequest(@Text @NotBlank @Size(max = 80) String name,
        @Text @NotNull @Pattern(regexp = "installment|preorder") String kind,
        @NotNull Boolean active, @NotNull Boolean allProducts,
        @Int @NotNull @Min(0) @Max(365) Integer graceDays,
        @Int @NotNull @Min(0) @Max(10000) Integer cancellationFeeBps,
        @NotNull @Size(min = 1, max = 24) List<@NotNull @Valid Step> steps,
        @Size(max = 500) List<@NotBlank String> productIds) {

    public record Step(@Int @NotNull @Min(1) @Max(10000) Integer percentBps, @Int @NotNull @Min(0) @Max(1095) Integer daysAfter) {}

    PaymentPlan plan() {
        return new PaymentPlan(null, name.trim(), kind, active, allProducts, graceDays, cancellationFeeBps,
                steps.stream().map(s -> new PaymentPlan.Step(s.percentBps(), s.daysAfter())).toList(),
                productIds == null ? List.of() : productIds);
    }
}
