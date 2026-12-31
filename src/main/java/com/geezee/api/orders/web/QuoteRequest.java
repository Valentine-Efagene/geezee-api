package com.geezee.api.orders.web;

import com.geezee.api.orders.web.CheckoutRequest.Line;
import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

/** {@code state} is where it is going, for the delivery fee. Without it the shop's usual fee is used. */
public record QuoteRequest(PatchField<Boolean> pickup, @Text @Size(max = 120) String state,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid Line> lines, PatchField<Boolean> preorder) {
    boolean ahead() { return preorder != null && Boolean.TRUE.equals(preorder.value()); }
    boolean collects() { return pickup != null && Boolean.TRUE.equals(pickup.value()); }
}
