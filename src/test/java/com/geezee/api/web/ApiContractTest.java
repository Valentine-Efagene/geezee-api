package com.geezee.api.web;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.json.JsonMapper;
import com.geezee.api.admin.catalog.web.AdminCatalogRequests.ProductRequest;
import com.geezee.api.auth.web.AuthController;
import com.geezee.api.auth.web.SignUpResponse;
import com.geezee.api.auth.web.TokenResponse;
import com.geezee.api.health.web.HealthResponseTypes.*;
import com.geezee.api.orders.web.CheckoutRequest;
import com.geezee.api.settings.domain.SettingsChange;
import com.geezee.api.settings.web.SettingsPatchRequest;
import com.geezee.api.users.domain.UserRole;
import com.geezee.api.users.web.UserProfile;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApiContractTest {
    private final JsonMapper json = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void patchDistinguishesOmittedValuesFromExplicitNull() throws Exception {
        var empty = json.readValue("{}", SettingsPatchRequest.class);
        assertTrue(empty.changes().isEmpty());

        var patch = json.readValue("""
                {"contactEmail":null,"contactPhone":"+2341234567890","defaultDeliveryFeeKobo":1200.0}
                """, SettingsPatchRequest.class);
        assertEquals(List.of(new SettingsChange.DeliveryFee(1200),
                new SettingsChange.Text(SettingsChange.Field.CONTACT_EMAIL, null),
                new SettingsChange.Text(SettingsChange.Field.CONTACT_PHONE, "+2341234567890")), patch.changes());

        var product = json.readValue("""
                {"featuredSortOrder":null,"variants":[{"sku":"A","label":"A","priceKobo":1000}],"collectionSlugs":[]}
                """, ProductRequest.class);
        assertTrue(product.edit(false).featuredSortOrderPresent());
        assertNull(product.edit(false).featuredSortOrder());
        assertEquals(1000, product.variantEdits().get(0).priceKobo());
        assertEquals(List.of(), product.collections());
    }

    @Test
    void jacksonDoesNotCoerceStringsOrFractionalNumbers() throws Exception {
        assertThrows(DatabindException.class, () -> json.readValue("""
                {"defaultDeliveryFeeKobo":"1200"}
                """, SettingsPatchRequest.class));
        assertThrows(DatabindException.class, () -> json.readValue("""
                {"collectionSlugs":[1]}
                """, ProductRequest.class));
        assertThrows(DatabindException.class, () -> json.readValue("""
                {"lines":[{"variantId":"v1","quantity":1.5}]}
                """, CheckoutRequest.class));
        var checkout = json.readValue("""
                {"lines":[{"variantId":"v1","quantity":2.0}]}
                """, CheckoutRequest.class);
        assertEquals(2, checkout.lines().get(0).quantity());
    }

    @Test
    void malformedFieldsStillUseTheLegacyErrorEnvelope() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new AuthController(null, null, null, null))
                .setControllerAdvice(new ApiExceptionHandler()).build();
        mvc.perform(post("/auth/sign-up").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","phone":"08031234567","password":"one secure password"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"statusCode":400,"message":"Invalid email"}
                        """, JsonCompareMode.STRICT));
        mvc.perform(post("/auth/sign-up").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":123,"phone":"08031234567","password":"one secure password"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"statusCode":400,"message":"Invalid email"}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void recordsPreserveNullableAndAbsentResponseFields() throws Exception {
        assertEquals(json.readTree("""
                {"needsConfirmation":true}
                """), json.valueToTree(new SignUpResponse(true, null)));
        assertEquals(json.readTree("""
                {"accessToken":"a","refreshToken":"r","expiresIn":900,"user":{"id":"1","email":"a@b.c","name":null,"phone":null,"role":"admin"}}
                """), json.readTree(json.writeValueAsString(
                        new TokenResponse("a", "r", 900, new UserProfile("1", "a@b.c", null, null, UserRole.ADMIN)))));
        var empty = new Checks(null);
        var up = new Checks(new Database("up", null));
        assertEquals(json.readTree("""
                {"status":"ok","info":{"database":{"status":"up"}},"error":{},"details":{"database":{"status":"up"}}}
                """), json.valueToTree(new HealthResponse("ok", up, empty, up)));
    }
}
