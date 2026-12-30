package com.geezee.api.reviews.web;

import com.geezee.api.admin.media.web.UploadResponse;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.orders.web.OrderAccessRequest;
import com.geezee.api.reviews.service.ReviewService;
import com.geezee.api.reviews.web.ReviewRequests.*;
import com.geezee.api.reviews.web.ReviewResponses.*;
import com.geezee.api.web.BadRequestException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class ReviewController {
    private final ReviewService reviews;
    ReviewController(ReviewService reviews) { this.reviews = reviews; }

    @GetMapping("/products/{slug}/reviews")
    ProductReviews published(@PathVariable String slug, @RequestParam(defaultValue = "0") int page) { return reviews.published(slug, page); }

    /** A POST so the token never ends up in a URL. */
    @PostMapping("/orders/{id}/reviews/mine")
    List<Reviewable> mine(@PathVariable String id, @Valid @RequestBody OrderAccessRequest body, @AuthenticationPrincipal SessionUser user) {
        return reviews.reviewable(id, body.paymentAccessToken(), user);
    }

    @PostMapping("/orders/{id}/reviews")
    List<Reviewable> write(@PathVariable String id, @Valid @RequestBody Write body, @AuthenticationPrincipal SessionUser user) {
        return reviews.write(id, body, user);
    }

    @PostMapping("/orders/{id}/reviews/photo-url")
    @ResponseStatus(HttpStatus.CREATED)
    UploadResponse photo(@PathVariable String id, @Valid @RequestBody PhotoUpload body, @AuthenticationPrincipal SessionUser user) {
        return reviews.photo(id, body, user);
    }

    @GetMapping("/admin/reviews")
    List<AdminReview> list(@RequestParam(defaultValue = "pending") String status) {
        if (!Set.of("pending", "published", "rejected").contains(status)) throw new BadRequestException("Invalid status");
        return reviews.withStatus(status);
    }

    @PatchMapping("/admin/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void moderate(@PathVariable String id, @Valid @RequestBody Moderate body, @AuthenticationPrincipal SessionUser user) {
        reviews.moderate(id, body.status(), user.id());
    }
}
