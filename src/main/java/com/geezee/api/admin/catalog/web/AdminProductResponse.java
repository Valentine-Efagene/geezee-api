package com.geezee.api.admin.catalog.web;

import com.geezee.api.catalog.web.CatalogResponses.MediaView;
import com.geezee.api.catalog.web.CatalogResponses.VariantView;
import java.util.List;

public record AdminProductResponse(String id, String slug, String name, String description, String careGuide,
        String deliveryInfo, String texture, String colour, String laceType, boolean isNewSeason, boolean isPublished,
        String status, Integer featuredSortOrder, boolean comingSoon, boolean canNotifyWaitlist, long waitlistCount,
        List<MediaView> media, List<VariantView> variants, List<String> collectionSlugs) {}
