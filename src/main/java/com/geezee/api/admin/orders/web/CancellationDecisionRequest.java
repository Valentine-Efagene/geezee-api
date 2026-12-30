package com.geezee.api.admin.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

/** {@code note} is emailed to the customer. */
public record CancellationDecisionRequest(@NotNull Boolean approve, @Text @Size(max = 500) String note) {}
