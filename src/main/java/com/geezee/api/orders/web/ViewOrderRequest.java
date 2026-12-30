package com.geezee.api.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

/** Sent as a body so the token never ends up in a URL. The signed-in owner needs neither the phone nor the token. */
public record ViewOrderRequest(@Text @NotNull @Size(min = 1, max = 64) String reference,
        @Text @Size(max = 32) String phone, @Text @Size(max = 128) String paymentAccessToken) {}
