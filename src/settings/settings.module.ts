import { Module } from '@nestjs/common';
import { CatalogAdminPolicy } from '../authorization/catalog-admin.policy.js';
import { AdminSettingsController } from './admin-settings.controller.js';
import { SettingsController } from './settings.controller.js';
import { ShopSettingsService } from './shop-settings.service.js';

@Module({
  controllers: [SettingsController, AdminSettingsController],
  providers: [ShopSettingsService, CatalogAdminPolicy],
  exports: [ShopSettingsService],
})
export class SettingsModule {}