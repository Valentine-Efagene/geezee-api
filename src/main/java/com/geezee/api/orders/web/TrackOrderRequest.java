package com.geezee.api.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

/** Guests give the phone. The token stands in for it in the browser that placed the order. */
public record TrackOrderRequest(@Text @NotNull @Size(min = 1, max = 32) String orderNumber,
        @Text @Size(min = 1, max = 32) String phone, @Text @Size(max = 128) String paymentAccessToken) {}
