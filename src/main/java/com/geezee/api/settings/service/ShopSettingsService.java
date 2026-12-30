package com.geezee.api.settings.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.deliveries.domain.DeliveryTime;
import com.geezee.api.geo.service.GeoService;
import com.geezee.api.settings.domain.SettingsChange;
import com.geezee.api.settings.domain.ShopSettings;
import com.geezee.api.settings.repository.ShopSettingsRepository;
import com.geezee.api.settings.web.SettingsResponses.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShopSettingsService {
    /** The shop delivers within Nigeria only. */
    private static final String COUNTRY = "NG";
    static final String DEFAULT_INSTAGRAM = "https://www.instagram.com/geezeehairs/";
    private final ShopSettingsRepository settings;
    private final GeoService geo;
    private final GeezeeProperties config;
    private final ShopContentService content;
    public ShopSettingsService(ShopSettingsRepository settings, GeoService geo, GeezeeProperties config, ShopContentService content) {
        this.content = content; this.settings = settings; this.geo = geo; this.config = config;
    }

    public Checkout getCheckoutSettings() {
        var row = getRow();
        return new Checkout(row.defaultDeliveryFeeKobo(), blankToNull(row.pickupAddress()), deliveryTimes());
    }

    public int deliveryCodeMaxAttempts() { return getRow().deliveryCodeMaxAttempts(); }

    public StoreContact getStoreContact() { return toStoreContact(getRow(), true); }

    /** The address shoppers are given. */
    public String contactEmail() { return contactEmail(getRow(), true); }

    /** The address saved in admin, with no config fallback. Null until the owner sets one. */
    public String storedContactEmail() { return blankToNull(getRow().contactEmail()); }

    public AdminSettings getAdminSettings() {
        var row = getRow();
        var contact = toStoreContact(row, false);
        return new AdminSettings(contact.contactEmail(), contact.contactPhone(), contact.whatsappNumber(), contact.whatsappUrl(),
                contact.instagramUrl(), contact.tiktokUrl(), contact.facebookUrl(), contact.twitterUrl(), contact.businessAddress(), contact.updatedAt(),
                row.defaultDeliveryFeeKobo(), row.deliveryCodeMaxAttempts(), blankToNull(row.geonamesUsername()), blankToNull(row.pickupAddress()),
                geo.listStates(COUNTRY).items().stream().map(s -> new StateFee(s.code(), s.name(), s.deliveryFeeKobo())).toList(),
                contact.sizeGuide(), contact.content(), contact.returnRules());
    }

    @Transactional
    public AdminSettings patch(List<SettingsChange> changes) {
        settings.ensureRow();
        var normalized = changes.stream().map(ShopSettingsService::normalizeChange).toList();
        settings.update(normalized);
        for (var change : normalized) {
            if (change instanceof SettingsChange.StateDeliveryFee fee) geo.setDeliveryFee(COUNTRY, fee.stateCode(), fee.kobo());
            else if (change instanceof SettingsChange.Page page) content.save(page);
            else if (change instanceof SettingsChange.TextureTile tile) content.save(tile);
        }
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
        return row == null ? new ShopSettings(0, SettingsChange.DeliveryCodeMaxAttempts.DEFAULT, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "") : row;
    }

    private StoreContact toStoreContact(ShopSettings row, boolean publicDefaults) {
        var number = blankToNull(row.whatsappNumber());
        String instagram = blankToNull(row.instagramUrl());
        if (instagram == null && publicDefaults) instagram = DEFAULT_INSTAGRAM;
        return new StoreContact(contactEmail(row, publicDefaults), blankToNull(row.contactPhone()), number, whatsappUrl(number),
                instagram, blankToNull(row.tiktokUrl()), blankToNull(row.facebookUrl()),
                blankToNull(row.twitterUrl()), blankToNull(row.businessAddress()),
                row.updatedAt() == null ? Instant.now().toString() : row.updatedAt(), deliveryTimes(),
                new SizeGuide(blankToNull(row.lengthGuide()), blankToNull(row.densityGuide()), blankToNull(row.capSizeGuide())), content.get(),
                new ReturnRules(row.restockingPercent(), row.returnExclusions().lines().map(String::trim).filter(line -> !line.isEmpty()).toList()));
    }

    private String contactEmail(ShopSettings row, boolean publicDefaults) {
        var saved = blankToNull(row.contactEmail());
        return saved == null && publicDefaults ? blankToNull(config.email().support()) : saved;
    }

    private static List<DeliveryTimes> deliveryTimes() {
        return Arrays.stream(DeliveryTime.values()).map(t -> new DeliveryTimes(t.label, t.state, t.minDays, t.maxDays)).toList();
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
