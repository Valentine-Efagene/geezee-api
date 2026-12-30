package com.geezee.api.admin.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

/** {@code reason} stays with the shop. {@code note} is emailed to the customer. */
public record ShopCancellationRequest(@Text @NotNull @Size(max = 500) String reason, @Text @Size(max = 500) String note) {}
