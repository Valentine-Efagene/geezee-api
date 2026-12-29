package com.geezee.api.auth.web;

import com.geezee.api.web.PatchField;
import com.geezee.api.web.RequestFields.Text;
import static com.geezee.api.web.RequestFields.EMAIL;
import jakarta.validation.constraints.*;

public final class AuthRequests {
    private AuthRequests() {}

    public record SignUp(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                         @Text @NotNull @Size(min = 12, max = 128) String password,
                         @Text @NotNull @Size(min = 7, max = 32) String phone,
                         PatchField<String> givenName, PatchField<String> familyName) {}

    public record SignIn(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                         @Text @NotNull @Size(max = 128) String password) {}

    public record Account(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email) {}

    public record Refresh(@Text @NotNull @Size(min = 1) String refreshToken) {}

    public record Confirm(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                          @Text @NotNull @Size(min = 1) String code) {}

    public record Reset(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                        @Text @NotNull @Size(min = 1) String code,
                        @Text @NotNull @Size(min = 12, max = 128) String password) {}

    public record Change(@Text @NotNull @Size(max = 128) String previousPassword,
                         @Text @NotNull @Size(min = 12, max = 128) String proposedPassword) {}
}
