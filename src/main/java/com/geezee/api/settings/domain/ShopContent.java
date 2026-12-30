package com.geezee.api.settings.domain;

import java.time.LocalDate;

/** What the owner can change about the shop's pages. */
public final class ShopContent {
    private ShopContent() {}

    /** {@code body} is HTML from {@code RichText}. */
    public record Page(String slug, String summary, String body, LocalDate updatedOn) {}

    /** {@code imageUrl} is null while the picture that comes with the site is used. */
    public record TextureTile(String texture, String imageUrl, String alt, String description) {}
}
