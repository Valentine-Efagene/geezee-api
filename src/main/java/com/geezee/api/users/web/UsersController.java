package com.geezee.api.users.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.users.service.UsersService;
import com.geezee.api.web.ApiTime;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.NigerianPhone;
import com.geezee.api.web.PatchField;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static com.geezee.api.web.RequestFields.required;
import static com.geezee.api.web.RequestFields.trim;

@RestController
class UsersController {
    private final UsersService users;
    UsersController(UsersService users) { this.users = users; }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal SessionUser session) {
        return profile(users.findById(session.id()));
    }

    @PatchMapping("/me")
    MeResponse update(@AuthenticationPrincipal SessionUser session, @Valid @RequestBody ProfilePatchRequest body) {
        var user = users.findById(session.id());
        if (user == null) throw new BadRequestException("Account not found");
        String name = user.name();
        if (body.name() != null) name = blankToNull(requiredName(body.name(), "name"));
        else if (body.givenName() != null || body.familyName() != null) {
            String given = body.givenName() == null ? first(user.name()) : requiredName(body.givenName(), "givenName");
            String family = body.familyName() == null ? rest(user.name()) : requiredName(body.familyName(), "familyName");
            name = blankToNull((given + " " + family).trim());
        }
        String phone = user.phone();
        if (body.phone() != null) {
            if (body.phone().value() == null || body.phone().value().isBlank())
                throw new BadRequestException("Enter a valid Nigerian phone number");
            phone = NigerianPhone.require(body.phone().value());
        }
        return profile(users.updateProfile(user.id(), name, phone));
    }

    private static MeResponse profile(com.geezee.api.users.domain.User user) {
        return new MeResponse(user.id(), user.email(), user.name(), user.phone(), user.role(), ApiTime.iso(user.createdAt()));
    }

    private static String requiredName(PatchField<String> field, String key) {
        if (field.value() == null) return "";
        return required(trim(field.value()), key, 1, 80);
    }

    private static String blankToNull(String value) { return value == null || value.isBlank() ? null : value; }

    private static String first(String name) {
        if (name == null || name.isBlank()) return "";
        return name.trim().split(" ", 2)[0];
    }

    private static String rest(String name) {
        if (name == null || name.isBlank()) return "";
        var parts = name.trim().split(" ", 2);
        return parts.length < 2 ? "" : parts[1];
    }
}
