package com.geezee.api.settings.repository;

import com.geezee.api.persistence.JdbcSupport;
import com.geezee.api.settings.domain.ShopContent.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class ShopContentRepository {
    private final JdbcSupport jdbc;
    public ShopContentRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public List<Page> pages() { return jdbc.rows("select * from shop_pages order by slug", ShopContentRepository::page); }

    /** Held until the transaction ends. */
    public Page lockPage(String slug) { return jdbc.one("select * from shop_pages where slug=? for update", ShopContentRepository::page, slug); }

    /** Without a date it counts as updated today, in Lagos. */
    public void savePage(Page page) {
        jdbc.update("update shop_pages set summary=?,body=?,updated_on=coalesce(cast(? as date),(now() at time zone 'Africa/Lagos')::date) where slug=?",
                page.summary(), page.body(), page.updatedOn(), page.slug());
    }

    public List<TextureTile> tiles() {
        return jdbc.rows("select * from texture_tiles order by texture", (r, n) ->
                new TextureTile(r.getString("texture"), r.getString("image_url"), r.getString("alt"), r.getString("description")));
    }

    public boolean saveTile(TextureTile tile) {
        return jdbc.update("update texture_tiles set image_url=?,alt=?,description=? where texture::text=?",
                tile.imageUrl(), tile.alt(), tile.description(), tile.texture()) == 1;
    }

    private static Page page(ResultSet r, int n) throws SQLException {
        return new Page(r.getString("slug"), r.getString("summary"), r.getString("body"), r.getObject("updated_on", LocalDate.class));
    }
}
