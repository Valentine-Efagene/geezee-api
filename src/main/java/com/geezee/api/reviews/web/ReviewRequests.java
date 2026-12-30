package com.geezee.api.reviews.web;

import com.geezee.api.web.RequestFields.Int;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;
import java.util.List;

/** The token is the one from checkout; the signed-in buyer needs none. */
public final class ReviewRequests {
    private ReviewRequests() {}

    public record Write(@Text @Size(max = 128) String paymentAccessToken, @Text @NotNull @Size(min = 1, max = 64) String productId,
            @Int @NotNull @Min(1) @Max(5) Integer rating, @Text @NotNull @Size(max = 2000) String body,
            @Size(max = 4) List<@NotNull @Size(max = 500) String> photos) {}

    public record PhotoUpload(@Text @Size(max = 128) String paymentAccessToken, @Text @NotNull @Size(max = 100) String contentType,
            @Int @NotNull @Min(1) @Max(MAX_PHOTO_BYTES) Integer bytes) {}

    public static final int MAX_PHOTO_BYTES = 8 * 1024 * 1024;

    public record Moderate(@Text @NotNull @Pattern(regexp = "published|rejected") String status) {}
}
