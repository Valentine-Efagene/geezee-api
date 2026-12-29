package com.geezee.api.users.web;

import com.geezee.api.web.PatchField;

public record ProfilePatchRequest(PatchField<String> name, PatchField<String> phone,
        PatchField<String> givenName, PatchField<String> familyName) {}
