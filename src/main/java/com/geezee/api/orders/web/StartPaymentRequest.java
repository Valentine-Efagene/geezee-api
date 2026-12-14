package com.geezee.api.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

public record StartPaymentRequest(@Text @NotNull @Size(min = 1) String paymentAccessToken) {}
