package com.geezee.api.auth.web;

/** Changing the password ends every session, so the page that did it gets a new one. */
public record ChangePasswordResponse(boolean ok, TokenResponse tokens) {}
