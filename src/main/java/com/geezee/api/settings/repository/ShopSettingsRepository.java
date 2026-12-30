package com.geezee.api.settings.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.settings.domain.SettingsChange;
import com.geezee.api.settings.domain.ShopSettings;
import com.geezee.api.web.ApiTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Repository
public class ShopSettingsRepository {
    private final JdbcSupport jdbc;

    public ShopSettingsRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    private static final String DEFAULT_ID = "default";

    public ShopSettings find() {
        return jdbc.one("""
                SELECT default_delivery_fee_kobo, delivery_code_max_attempts, contact_email, contact_phone, whatsapp_number,
                       instagram_url, tiktok_url, facebook_url, twitter_url, business_address, geonames_username, pickup_address, updated_at,
                       length_guide, density_guide, cap_size_guide,
                       restocking_percent, return_exclusions
                FROM shop_settings WHERE id = ?
                LIMIT 1
                """, (r, row) -> {
                    var updated = r.getObject("updated_at");
                    return new ShopSettings(r.getInt("default_delivery_fee_kobo"), r.getInt("delivery_code_max_attempts"),
                            r.getString("contact_email"), r.getString("contact_phone"),
                            r.getString("whatsapp_number"), r.getString("instagram_url"),
                            r.getString("tiktok_url"), r.getString("facebook_url"),
                            r.getString("twitter_url"), r.getString("business_address"),
                            r.getString("geonames_username"), r.getString("pickup_address"),
                            updated instanceof java.sql.Timestamp stamp ? ApiTime.iso(stamp.toInstant()) :
                                    updated == null ? null : updated.toString(),
                            r.getString("length_guide"), r.getString("density_guide"), r.getString("cap_size_guide"),
                            r.getBigDecimal("restocking_percent") == null ? null : r.getDouble("restocking_percent"), r.getString("return_exclusions"));
                }, DEFAULT_ID);
    }

    public void ensureRow() {
        jdbc.update("""
                INSERT INTO shop_settings (id, default_delivery_fee_kobo, updated_at)
                VALUES (?, 0, NOW())
                ON CONFLICT (id) DO NOTHING
                """, DEFAULT_ID);
    }

    public void update(List<SettingsChange> changes) {
        var columns = new ArrayList<String>();
        var args = new ArrayList<Object>();
        for (var change : changes) {
            if (change instanceof SettingsChange.DeliveryFee fee) {
                columns.add("default_delivery_fee_kobo=?");
                args.add(fee.kobo());
            } else if (change instanceof SettingsChange.DeliveryCodeMaxAttempts attempts) {
                columns.add("delivery_code_max_attempts=?");
                args.add(attempts.value());
            } else if (change instanceof SettingsChange.RestockingPercent percent) {
                columns.add("restocking_percent=?");
                args.add(percent.value());
            } else if (change instanceof SettingsChange.Text text) {
                columns.add(text.field().name().toLowerCase(Locale.ROOT) + "=?");
                args.add(text.value());
            }
        }
        columns.add("updated_at=now()");
        args.add(DEFAULT_ID);
        jdbc.update("update shop_settings set " + String.join(",",columns) + " where id=?", args.toArray());
    }
}
