package com.geezee.api.addresses.web;

import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.Text;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AddressRequests {
    private AddressRequests() {}

    public record Create(@Text @NotNull @Size(min = 1, max = 80) String recipientFirstName,
            @Text @NotNull @Size(min = 1, max = 80) String recipientLastName,
            @Text @NotNull @Size(min = 7, max = 32) String phone,
            PatchField<String> whatsappNumber,
            @Text @NotNull @Size(min = 1, max = 80) String state,
            @Text @NotNull @Size(min = 1, max = 80) String city,
            @Text @NotNull @Size(min = 1, max = 300) String address,
            PatchField<String> landmark,
            PatchField<Boolean> isDefault) {}

    public record Patch(PatchField<String> recipientFirstName,
            PatchField<String> recipientLastName,
            PatchField<String> phone,
            PatchField<String> whatsappNumber,
            PatchField<String> state,
            PatchField<String> city,
            PatchField<String> address,
            PatchField<String> landmark,
            PatchField<Boolean> isDefault) {}
}
