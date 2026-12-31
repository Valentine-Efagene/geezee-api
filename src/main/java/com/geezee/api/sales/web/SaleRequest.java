package com.geezee.api.sales.web;

import com.geezee.api.sales.domain.Sale;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.RequestFields.Int;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;

/** Percentages are in hundredths of a percent, so 1250 is 12.5%. Amounts are whole naira. */
public record SaleRequest(@Text @NotBlank @Size(max = 80) String name, @Text @NotNull String startsOn, @Text @NotNull String endsOn,
        @NotNull @Size(max = 5000) List<@NotNull @Valid Discount> rules) {

    public record Discount(@Text @NotBlank String productId, @Text String variantId, @Text String planId,
            @Int @Min(1) @Max(9999) Integer percentBps, @Int @Min(100) Integer amountKobo) {
        @AssertTrue(message = "Discounts must be in whole naira") boolean isWholeNaira() { return amountKobo == null || amountKobo % 100 == 0; }
    }

    Sale sale() {
        return new Sale(null, name.trim(), day(startsOn), day(endsOn), null,
                rules.stream().map(r -> new Sale.Rule(r.productId(), r.variantId(), r.planId(), r.percentBps(), r.amountKobo())).toList());
    }

    private static LocalDate day(String text) {
        try { return LocalDate.parse(text); } catch (DateTimeException bad) { throw new BadRequestException("Enter a date"); }
    }
}
