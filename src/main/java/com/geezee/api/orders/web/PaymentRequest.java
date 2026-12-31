package com.geezee.api.orders.web;

import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.Size;

/** {@code payAll} pays everything left on an order paid in parts, instead of only the next payment. */
public record PaymentRequest(@Text @Size(max = 128) String paymentAccessToken, PatchField<Boolean> payAll) {
    boolean all() { return payAll != null && Boolean.TRUE.equals(payAll.value()); }
}
