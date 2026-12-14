package com.geezee.api.settings.web;

import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.settings.web.SettingsResponses.AdminSettings;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/settings")
class AdminSettingsController {
    private final ShopSettingsService settings;
    AdminSettingsController(ShopSettingsService settings) { this.settings = settings; }
    @GetMapping AdminSettings get() { return settings.getAdminSettings(); }
    @PatchMapping AdminSettings patch(@Valid @RequestBody SettingsPatchRequest body) { return settings.patch(body.changes()); }
}
