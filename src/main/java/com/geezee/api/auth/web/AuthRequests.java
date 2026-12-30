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
                         PatchField<String> givenName, PatchField<String> familyName,
                         @Text @Size(min = 16, max = 64) String deviceId) {}

    public record SignIn(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                         @Text @NotNull @Size(max = 128) String password,
                         /* A random value the browser keeps, so only new browsers are reported. */
                         @Text @Size(min = 16, max = 64) String deviceId) {}

    public record SecondStep(@Text @NotNull @Size(min = 1, max = 64) String challenge,
                             @Text @NotNull @Size(min = 1, max = 32) String code,
                             @Text @Size(min = 16, max = 64) String deviceId) {}

    public record Google(@Text @NotNull @Size(min = 1, max = 4096) String credential,
                         @Text @Size(min = 16, max = 64) String deviceId) {}

    public record Account(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email) {}

    public record Refresh(@Text @NotNull @Size(min = 1) String refreshToken) {}

    public record Confirm(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                          @Text @NotNull @Size(min = 1) String code,
                          @Text @Size(min = 16, max = 64) String deviceId) {}

    public record Reset(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                        @Text @NotNull @Size(min = 1) String code,
                        @Text @NotNull @Size(min = 12, max = 128) String password) {}

    public record Change(@Text @NotNull @Size(max = 128) String previousPassword,
                         @Text @NotNull @Size(min = 12, max = 128) String proposedPassword) {}
}
