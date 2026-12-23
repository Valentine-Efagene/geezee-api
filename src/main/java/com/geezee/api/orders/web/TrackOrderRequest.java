package com.geezee.api.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

public record TrackOrderRequest(@Text @NotNull @Size(min = 1, max = 32) String orderNumber,
        @Text @NotNull @Size(min = 1, max = 32) String phone) {}
