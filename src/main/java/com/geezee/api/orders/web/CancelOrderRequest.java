package com.geezee.api.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

public record CancelOrderRequest(@Text @Size(max = 128) String paymentAccessToken, @Text @Size(max = 500) String reason) {}
