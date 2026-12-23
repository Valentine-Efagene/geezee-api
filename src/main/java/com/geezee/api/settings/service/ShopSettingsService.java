package com.geezee.api.settings.service;

import com.geezee.api.settings.domain.SettingsChange;
import com.geezee.api.settings.domain.ShopSettings;
import com.geezee.api.settings.repository.ShopSettingsRepository;
import com.geezee.api.settings.web.SettingsResponses.*;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ShopSettingsService {
    private final ShopSettingsRepository settings;
    public ShopSettingsService(ShopSettingsRepository settings) { this.settings = settings; }

    public Checkout getCheckoutSettings() {
        var row = getRow();
        return new Checkout(row.defaultDeliveryFeeKobo(), blankToNull(row.pickupAddress()));
    }

    public StoreContact getStoreContact() { return toStoreContact(getRow()); }

    public AdminSettings getAdminSettings() {
        var row = getRow();
        var contact = toStoreContact(row);
        return new AdminSettings(contact.contactEmail(), contact.contactPhone(), contact.whatsappNumber(), contact.whatsappUrl(),
                contact.instagramUrl(), contact.tiktokUrl(), contact.facebookUrl(), contact.twitterUrl(), contact.businessAddress(), contact.updatedAt(),
                row.defaultDeliveryFeeKobo(), blankToNull(row.geonamesUsername()), blankToNull(row.pickupAddress()));
    }

    public AdminSettings patch(List<SettingsChange> changes) {
        settings.ensureRow();
        var normalized = changes.stream().map(ShopSettingsService::normalizeChange).toList();
        settings.update(normalized);
        return getAdminSettings();
    }

    private static SettingsChange normalizeChange(SettingsChange change) {
        if (change instanceof SettingsChange.Text text && text.field() != SettingsChange.Field.GEONAMES_USERNAME)
            return new SettingsChange.Text(text.field(), blankToNull(text.value()));
        return change;
    }

    private ShopSettings getRow() {
        settings.ensureRow();
        var row = settings.find();
        return row == null ? new ShopSettings(0, null, null, null, null, null, null, null, null, null, null, null) : row;
    }

    private static StoreContact toStoreContact(ShopSettings row) {
        var number = blankToNull(row.whatsappNumber());
        return new StoreContact(blankToNull(row.contactEmail()), blankToNull(row.contactPhone()), number, whatsappUrl(number),
                blankToNull(row.instagramUrl()), blankToNull(row.tiktokUrl()), blankToNull(row.facebookUrl()),
                blankToNull(row.twitterUrl()), blankToNull(row.businessAddress()),
                row.updatedAt() == null ? Instant.now().toString() : row.updatedAt());
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        var trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String whatsappUrl(String number) {
        if (number == null) return null;
        var digits = number.replaceAll("\\D", "");
        return digits.isEmpty() ? null : "https://wa.me/" + digits;
    }
}
