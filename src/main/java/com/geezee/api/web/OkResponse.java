package com.geezee.api.web;

public record OkResponse(boolean ok) {
    public static final OkResponse OK = new OkResponse(true);
}
