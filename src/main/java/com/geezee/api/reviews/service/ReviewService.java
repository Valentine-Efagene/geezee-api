package com.geezee.api.reviews.service;

import com.geezee.api.admin.media.service.MediaService;
import com.geezee.api.admin.media.web.UploadResponse;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.deliveries.domain.DeliveryStatus;
import com.geezee.api.deliveries.repository.DeliveryRepository;
import com.geezee.api.orders.domain.OrderRows.Order;
import com.geezee.api.orders.service.OrdersService;
import com.geezee.api.reviews.domain.Review;
import com.geezee.api.reviews.repository.ReviewRepository;
import com.geezee.api.reviews.web.ReviewRequests.*;
import com.geezee.api.reviews.web.ReviewResponses.*;
import com.geezee.api.web.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Only someone whose order was delivered can review what was in it, and the shop reads each review before shoppers do. */
@Service
public class ReviewService {
    private static final int PAGE = 20;
    private final ReviewRepository reviews;
    private final OrdersService orders;
    private final DeliveryRepository deliveries;
    private final MediaService media;
    private final GeezeeProperties config;

    public ReviewService(ReviewRepository reviews, OrdersService orders, DeliveryRepository deliveries, MediaService media, GeezeeProperties config) {
        this.reviews = reviews; this.orders = orders; this.deliveries = deliveries; this.media = media; this.config = config;
    }

    public ProductReviews published(String slug, int page) {
        var summary = reviews.summary(slug);
        var items = summary.count() == 0 ? List.<Review>of() : reviews.published(slug, PAGE, Math.max(0, Math.min(page, 1000)) * PAGE);
        return new ProductReviews(summary.count(), summary.average(), items.stream().map(r -> new PublicReview(r.id(), r.authorName(),
                r.rating(), r.body(), r.photos(), ApiTime.iso(r.createdAt()))).toList());
    }

    /** What the buyer can review. Empty until the order is delivered or picked up. */
    public List<Reviewable> reviewable(String order, String token, SessionUser user) {
        if (!delivered(orders.requireBuyer(order, token, user))) return List.of();
        var written = reviews.forOrder(order);
        return reviews.bought(order).stream().map(p -> written.stream().filter(r -> r.productId().equals(p.productId())).findFirst()
                .map(r -> new Reviewable(p.productId(), p.name(), p.slug(), r.status(), r.rating(), r.body(), r.photos()))
                .orElse(new Reviewable(p.productId(), p.name(), p.slug(), null, null, null, null))).toList();
    }

    public List<Reviewable> write(String id, Write body, SessionUser user) {
        var order = deliveredOrder(id, body.paymentAccessToken(), user);
        if (reviews.bought(id).stream().noneMatch(p -> p.productId().equals(body.productId())))
            throw new NotFoundException("Product not found on this order");
        String text = body.body().trim();
        if (text.isEmpty()) throw new BadRequestException("Write a few words about it");
        var photos = body.photos() == null ? List.<String>of() : body.photos();
        String own = media.publicUrl(folder(id));
        for (var photo : photos)
            if (!photo.startsWith(own) || !photo.substring(own.length()).matches("[0-9a-f-]{36}\\.(jpg|png|webp)"))
                throw new BadRequestException("Invalid photos");
        reviews.save(UUID.randomUUID().toString(), body.productId(), id, displayName(order.customerName()), body.rating(), text, photos);
        return reviewable(id, body.paymentAccessToken(), user);
    }

    public UploadResponse photo(String id, PhotoUpload body, SessionUser user) {
        deliveredOrder(id, body.paymentAccessToken(), user);
        return media.uploadPhoto(folder(id), body.contentType(), body.bytes());
    }

    public List<AdminReview> withStatus(String status) {
        return reviews.withStatus(status).stream().map(r -> new AdminReview(r.id(), r.productName(), r.productSlug(), r.orderId(),
                r.authorName(), r.rating(), r.body(), r.photos(), r.status(), ApiTime.iso(r.createdAt()))).toList();
    }

    public void moderate(String id, String status, String actor) {
        if (!reviews.moderate(id, status, actor)) throw new NotFoundException("Review not found");
    }

    private Order deliveredOrder(String id, String token, SessionUser user) {
        var order = orders.requireBuyer(id, token, user);
        if (!delivered(order)) throw new ApiStatusException(HttpStatus.CONFLICT, "You can review this once you have it");
        return order;
    }

    private boolean delivered(Order order) {
        var delivery = deliveries.find(order.id());
        return "paid".equals(order.status()) && delivery != null
                && (delivery.status() == DeliveryStatus.DELIVERED || delivery.status() == DeliveryStatus.PICKED_UP);
    }

    private String folder(String order) { return "reviews/" + config.stage() + "/" + order + "/"; }

    /** "Ada Obi" is shown as "Ada O." */
    static String displayName(String name) {
        var parts = name == null || name.isBlank() ? new String[] {"Customer"} : name.trim().split("\\s+");
        return parts.length == 1 ? parts[0] : parts[0] + " " + parts[parts.length - 1].substring(0, 1).toUpperCase(java.util.Locale.ROOT) + ".";
    }
}
