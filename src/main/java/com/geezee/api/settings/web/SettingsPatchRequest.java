package com.geezee.api.settings.web;

import com.geezee.api.settings.domain.SettingsChange;
import com.geezee.api.settings.domain.SettingsChange.DeliveryCodeMaxAttempts;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.PatchField;
import java.util.ArrayList;
import java.util.List;
import static com.geezee.api.settings.domain.SettingsChange.Field.*;
import static com.geezee.api.web.RequestFields.*;

public record SettingsPatchRequest(PatchField<Integer> defaultDeliveryFeeKobo,
        PatchField<Integer> deliveryCodeMaxAttempts,
        PatchField<String> contactEmail,
        PatchField<String> contactPhone,
        PatchField<String> whatsappNumber,
        PatchField<String> instagramUrl,
        PatchField<String> tiktokUrl,
        PatchField<String> facebookUrl,
        PatchField<String> twitterUrl,
        PatchField<String> businessAddress,
        PatchField<String> pickupAddress,
        PatchField<String> geonamesUsername,
        PatchField<String> lengthGuide,
        PatchField<String> densityGuide,
        PatchField<String> capSizeGuide,
        PatchField<List<StateFee>> stateDeliveryFees) {

    /** States left out of the list keep the fee they have. */
    public record StateFee(String code, PatchField<Integer> feeKobo) {}

    public List<SettingsChange> changes() {
        var changes = new ArrayList<SettingsChange>();
        if (defaultDeliveryFeeKobo != null) {
            var value = defaultDeliveryFeeKobo.value();
            if (value == null || value < 0) throw new BadRequestException("Invalid defaultDeliveryFeeKobo");
            changes.add(new SettingsChange.DeliveryFee(value));
        }
        if (deliveryCodeMaxAttempts != null) {
            var value = deliveryCodeMaxAttempts.value();
            if (value == null || value < DeliveryCodeMaxAttempts.MIN || value > DeliveryCodeMaxAttempts.MAX)
                throw new BadRequestException("Wrong delivery codes allowed must be from %d to %d"
                        .formatted(DeliveryCodeMaxAttempts.MIN, DeliveryCodeMaxAttempts.MAX));
            changes.add(new DeliveryCodeMaxAttempts(value));
        }
        add(changes, CONTACT_EMAIL, contactEmail, "contactEmail", 200);
        add(changes, CONTACT_PHONE, contactPhone, "contactPhone", 24);
        add(changes, WHATSAPP_NUMBER, whatsappNumber, "whatsappNumber", 24);
        add(changes, INSTAGRAM_URL, instagramUrl, "instagramUrl", 500);
        add(changes, TIKTOK_URL, tiktokUrl, "tiktokUrl", 500);
        add(changes, FACEBOOK_URL, facebookUrl, "facebookUrl", 500);
        add(changes, TWITTER_URL, twitterUrl, "twitterUrl", 500);
        add(changes, BUSINESS_ADDRESS, businessAddress, "businessAddress", 1000);
        add(changes, PICKUP_ADDRESS, pickupAddress, "pickupAddress", 1000);
        add(changes, GEONAMES_USERNAME, geonamesUsername, "geonamesUsername", 64);
        add(changes, LENGTH_GUIDE, lengthGuide, "lengthGuide", 2000);
        add(changes, DENSITY_GUIDE, densityGuide, "densityGuide", 2000);
        add(changes, CAP_SIZE_GUIDE, capSizeGuide, "capSizeGuide", 2000);
        if (stateDeliveryFees != null) {
            if (stateDeliveryFees.value() == null) throw new BadRequestException("Invalid stateDeliveryFees");
            for (var fee : stateDeliveryFees.value()) {
                if (fee == null || fee.code() == null || fee.feeKobo() == null
                        || fee.feeKobo().value() != null && fee.feeKobo().value() < 0)
                    throw new BadRequestException("Invalid stateDeliveryFees");
                changes.add(new SettingsChange.StateDeliveryFee(fee.code(), fee.feeKobo().value()));
            }
        }
        return changes;
    }

    private static void add(List<SettingsChange> changes, SettingsChange.Field field, PatchField<String> input,
                            String key, int max) {
        if (input == null) return;
        var s = input.value();
        if (s != null) {
            required(s, key, 0, max);
            if (!s.isEmpty()) {
                boolean valid = switch (field) {
                    case CONTACT_PHONE, WHATSAPP_NUMBER -> s.matches("\\+?[0-9]{7,15}");
                    case CONTACT_EMAIL -> s.matches(EMAIL);
                    case INSTAGRAM_URL, TIKTOK_URL, FACEBOOK_URL, TWITTER_URL -> isUrl(s);
                    default -> true;
                };
                if (!valid) throw new BadRequestException("Invalid " + key);
            }
        }
        changes.add(new SettingsChange.Text(field, s));
    }

    private static boolean isUrl(String s) {
        try {
            var uri = java.net.URI.create(s);
            return uri.getHost() != null && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        }
        catch (IllegalArgumentException ex) { return false; }
    }
}
