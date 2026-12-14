package com.geezee.api.settings.web;

import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.settings.web.SettingsResponses.*;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/settings")
public class SettingsController {

    private final ShopSettingsService shopSettings;

    public SettingsController(ShopSettingsService shopSettings) {
        this.shopSettings = shopSettings;
    }

    @GetMapping("checkout")
    public Checkout checkout() {
        return shopSettings.getCheckoutSettings();
    }

    @GetMapping("store")
    public StoreContact store() {
        return shopSettings.getStoreContact();
    }
}
