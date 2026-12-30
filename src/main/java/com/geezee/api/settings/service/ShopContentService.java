package com.geezee.api.settings.service;

import com.geezee.api.admin.media.service.MediaService;
import com.geezee.api.settings.domain.SettingsChange;
import com.geezee.api.settings.domain.ShopContent.*;
import com.geezee.api.settings.repository.ShopContentRepository;
import com.geezee.api.settings.web.SettingsResponses.*;
import com.geezee.api.web.BadRequestException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class ShopContentService {
    private final ShopContentRepository content;
    private final MediaService media;
    public ShopContentService(ShopContentRepository content, MediaService media) { this.content = content; this.media = media; }

    public Content get() {
        return new Content(
                // Cleaned again, in case something was put in the database another way.
                content.pages().stream().map(p -> new PageView(p.slug(), p.summary(), RichText.clean(p.body()), p.updatedOn().toString())).toList(),
                content.tiles().stream().map(t -> new TextureTileView(t.texture(), t.imageUrl(), t.alt(), t.description())).toList());
    }

    /** Changed words get today's date, unless a date came with them. Saving the same words again keeps the date. */
    void save(SettingsChange.Page change) {
        var before = content.lockPage(change.slug());
        if (before == null) throw new BadRequestException("Unknown page " + change.slug());
        if (change.updatedOn() != null && change.updatedOn().isAfter(LocalDate.now(ZoneId.of("Africa/Lagos"))))
            throw new BadRequestException("The updated date can't be in the future");
        String summary = change.summary() == null ? before.summary() : change.summary().trim();
        String body = change.body() == null ? before.body() : RichText.clean(change.body());
        if (RichText.isBlank(body) && !RichText.isBlank(before.body())) throw new BadRequestException("Write something for this page");
        boolean changed = !summary.equals(before.summary()) || !body.equals(RichText.clean(before.body()));
        content.savePage(new Page(change.slug(), summary, body, change.updatedOn() != null ? change.updatedOn() : changed ? null : before.updatedOn()));
    }

    void save(SettingsChange.TextureTile tile) {
        boolean known = content.tiles().stream().anyMatch(t -> t.texture().equals(tile.texture()) && Objects.equals(t.imageUrl(), tile.imageUrl()));
        // The site can only show pictures from its own storage.
        if (tile.imageUrl() != null && !known && !tile.imageUrl().startsWith(media.publicUrl("products/")))
            throw new BadRequestException("Upload the picture first");
        if (!content.saveTile(new TextureTile(tile.texture(), tile.imageUrl(), tile.alt().trim(), tile.description().trim())))
            throw new BadRequestException("Unknown texture " + tile.texture());
    }
}
