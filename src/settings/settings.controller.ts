import { Controller, Get } from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Public } from '@nestjs/authentication';
import { ShopSettingsService } from './shop-settings.service.js';

@ApiTags('settings')
@Public()
@Controller('settings')
export class SettingsController {
  constructor(private readonly shopSettings: ShopSettingsService) {}

  @Get('checkout')
  @ApiOperation({ summary: 'Public checkout settings (delivery fee)' })
  getCheckout() {
    return this.shopSettings.getCheckoutSettings();
  }

  @Get('store')
  @ApiOperation({ summary: 'Public store contact and social links' })
  getStore() {
    return this.shopSettings.getStoreContact();
  }
}