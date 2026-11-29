import { Body, Controller, Get, Patch } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { CurrentUser } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import { CatalogAdminPolicy } from '../authorization/catalog-admin.policy.js';
import type { SessionUser } from '../auth/session-user.js';
import {
  updateShopSettingsSchema,
  type UpdateShopSettingsDto,
} from './settings.schemas.js';
import { ShopSettingsService } from './shop-settings.service.js';

@ApiTags('admin')
@ApiBearerAuth('access-token')
@Controller('admin/settings')
export class AdminSettingsController {
  constructor(private readonly shopSettings: ShopSettingsService) {}

  @Get()
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Read shop settings' })
  read(@CurrentUser() _user: SessionUser) {
    return this.shopSettings.getAdminSettings();
  }

  @Patch()
  @Can(CatalogAdminPolicy, 'update')
  @ApiOperation({ summary: 'Update shop settings' })
  update(
    @CurrentUser() _user: SessionUser,
    @Body() body: UpdateShopSettingsDto,
  ) {
    updateShopSettingsSchema.parse(body);
    return this.shopSettings.updateSettings(body);
  }
}