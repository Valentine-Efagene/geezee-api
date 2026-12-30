package com.geezee.api.orders.web;

import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;

/** Sent by the buyer: the token from checkout, or nothing when they are signed in to the account that ordered. */
public record OrderAccessRequest(@Text @Size(max = 128) String paymentAccessToken) {}
