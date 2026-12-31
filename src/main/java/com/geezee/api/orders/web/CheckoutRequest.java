package com.geezee.api.orders.web;

import com.geezee.api.location.web.DeliveryRequest;
import com.geezee.api.orders.domain.CheckoutCommand;
import com.geezee.api.orders.domain.PreviousOrder;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Locale;
import static com.geezee.api.web.RequestFields.*;

public record CheckoutRequest(@Text @Size(min = 1, max = 200) String customerName,
        @Text @Size(min = 7, max = 32) String customerPhone,
        @Text @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String customerEmail,
        PatchField<String> idempotencyKey,
        PatchField<Boolean> pickup,
        PatchField<String> addressId,
        PatchField<Boolean> saveAddress,
        @Valid DeliveryRequest delivery,
        @Text @Size(max = 64) String previousOrderId,
        @Text @Size(max = 128) String previousPaymentAccessToken,
        @NotEmpty List<@NotNull @Valid Line> lines,
        @Text @Size(max = 64) String planId,
        @Int @PositiveOrZero Integer expectedTotalKobo) {

    public record Line(@Text @NotNull @Size(min = 1) String variantId, @Int @NotNull @Positive Integer quantity) {}

    /** The order this browser last left unpaid, so a changed bag replaces it. */
    public PreviousOrder previous() {
        return previousOrderId == null || previousOrderId.isBlank() ? null : new PreviousOrder(previousOrderId, previousPaymentAccessToken);
    }

    public CheckoutCommand command() {
        boolean collects = pickup != null && Boolean.TRUE.equals(pickup.value());
        String saved = addressId == null || addressId.value() == null || addressId.value().isBlank() ? null : addressId.value().trim();
        if (!collects && delivery == null && saved == null) throw new BadRequestException("Invalid delivery");
        if (!collects && delivery != null && saved != null) throw new BadRequestException("Choose a saved address or enter a new one");
        boolean keep = saveAddress != null && Boolean.TRUE.equals(saveAddress.value());
        return new CheckoutCommand(trimToNull(customerName), customerPhone, customerEmail == null ? null : customerEmail.toLowerCase(Locale.ROOT),
                idempotencyKey == null ? "" : required(idempotencyKey.value(), "idempotencyKey", 8, 64).trim(),
                collects, collects ? null : saved, keep && !collects,
                collects || saved != null ? null : delivery.toAddress(),
                lines.stream().map(l -> new CheckoutCommand.Line(l.variantId(), l.quantity())).toList(),
                trimToNull(planId), expectedTotalKobo);
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
