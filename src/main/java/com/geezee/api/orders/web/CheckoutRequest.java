package com.geezee.api.orders.web;

import com.geezee.api.location.web.DeliveryRequest;
import com.geezee.api.orders.domain.CheckoutCommand;
import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Locale;
import static com.geezee.api.web.RequestFields.*;

public record CheckoutRequest(@Text @NotNull @Size(min = 1, max = 200) String customerName,
        @Text @NotNull @Size(min = 7, max = 32) String customerPhone,
        @Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String customerEmail,
        PatchField<String> idempotencyKey,
        @Valid @NotNull DeliveryRequest delivery,
        @NotEmpty List<@NotNull @Valid Line> lines) {

    public record Line(@Text @NotNull @Size(min = 1) String variantId, @Int @NotNull @Positive Integer quantity) {}

    public CheckoutCommand command() {
        return new CheckoutCommand(customerName.trim(), customerPhone, customerEmail.toLowerCase(Locale.ROOT),
                idempotencyKey == null ? "" : required(idempotencyKey.value(), "idempotencyKey", 8, 64).trim(),
                delivery.toAddress(), lines.stream().map(l -> new CheckoutCommand.Line(l.variantId(), l.quantity())).toList());
    }

}
