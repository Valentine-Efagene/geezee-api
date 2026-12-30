package com.geezee.api.waitlist.web;

public final class WaitlistResponses {
    private WaitlistResponses() {}

    public record Joined(String id, String email, boolean alreadyJoined) {}

    public record Entry(String id, String productId, String name, String email, String phone, String preferredLength,
            String createdAt, String notifiedAt, String notifyStatus, String notifyError, String variantId, String variantLabel) {}

    public record NotifyResult(int attempted, int sent, int failed) {}
}
