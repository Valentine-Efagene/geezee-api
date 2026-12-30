package com.geezee.api.waitlist.web;

import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.*;
import java.util.Locale;
import static com.geezee.api.web.RequestFields.*;

/** With a {@code variantId} it asks to be told when that sold-out option is back, and needs only an email. */
public record JoinWaitlistRequest(@Text String name, @Text @NotNull String email,
        @Text @Size(max = 24) String phone, PatchField<String> preferredLength,
        @Text @Size(max = 64) String variantId) {

    public String cleanName() { return required(trim(name), "name", 1, 120); }
    public String optionalName() { return name == null || name.isBlank() ? null : cleanName(); }
    public String address() {
        var address = required(email.trim(), "email", 1, 200);
        if (!address.matches(EMAIL)) throw new BadRequestException("Invalid email");
        return address.toLowerCase(Locale.ROOT);
    }

    public String cleanPhone() {
        if (phone != null && !phone.isEmpty() && !phone.matches("\\+?[0-9]{7,15}"))
            throw new BadRequestException("Invalid phone number");
        return nullable(phone);
    }

    public String length() {
        return preferredLength == null ? null : nullable(required(trim(preferredLength.value()), "preferredLength", 0, 32));
    }

    private static String nullable(String s) { return s == null || s.isBlank() ? null : s; }
}
