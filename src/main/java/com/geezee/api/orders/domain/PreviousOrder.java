package com.geezee.api.orders.domain;

/** The unpaid order this checkout takes over from, with the token that proves whose it is. */
public record PreviousOrder(String id, String paymentAccessToken) {}
