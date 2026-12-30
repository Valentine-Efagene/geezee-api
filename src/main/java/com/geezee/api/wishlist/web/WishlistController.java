package com.geezee.api.wishlist.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.catalog.service.CatalogService;
import com.geezee.api.catalog.web.CatalogResponses.ProductCard;
import com.geezee.api.wishlist.repository.WishlistRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Guests keep their wishlist in the browser; signing in adds it to the one on the account. */
@RestController
@RequestMapping("/wishlist")
class WishlistController {
    private final WishlistRepository wishlist;
    private final CatalogService catalog;
    WishlistController(WishlistRepository wishlist, CatalogService catalog) { this.wishlist = wishlist; this.catalog = catalog; }

    record Add(@NotNull @Size(max = 200) List<@NotNull @Size(max = 64) String> productIds) {}

    @GetMapping
    List<ProductCard> list(@AuthenticationPrincipal SessionUser user) { return catalog.cards(wishlist.productIds(user.id())); }

    @PostMapping
    List<ProductCard> add(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody Add body) {
        for (var id : body.productIds()) wishlist.add(user.id(), id);
        return list(user);
    }

    @DeleteMapping("/{productId}")
    List<ProductCard> remove(@AuthenticationPrincipal SessionUser user, @PathVariable String productId) {
        wishlist.remove(user.id(), productId);
        return list(user);
    }
}
