import { Inject, Injectable, type OnModuleInit } from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { shopSettings } from '../db/schema.js';
import { ensureShopSettings } from '../db/seed-shop-settings.js';

const DEFAULT_SHOP_SETTINGS_ID = 'default';

export type CheckoutSettingsView = {
  defaultDeliveryFeeKobo: number;
};

@Injectable()
export class ShopSettingsService implements OnModuleInit {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  async onModuleInit(): Promise<void> {
    await ensureShopSettings(this.db);
  }

  private async getRow() {
    await ensureShopSettings(this.db);
    const [row] = await this.db
      .select()
      .from(shopSettings)
      .where(eq(shopSettings.id, DEFAULT_SHOP_SETTINGS_ID))
      .limit(1);
    return row!;
  }

  async getCheckoutSettings(): Promise<CheckoutSettingsView> {
    const row = await this.getRow();
    return { defaultDeliveryFeeKobo: row.defaultDeliveryFeeKobo };
  }

  async getGeonamesUsername(): Promise<string | null> {
    const row = await this.getRow();
    const value = row.geonamesUsername?.trim();
    return value || null;
  }

  async getDefaultDeliveryFeeKobo(): Promise<number> {
    const row = await this.getRow();
    return row.defaultDeliveryFeeKobo;
  }

  async updateSettings(patch: {
    defaultDeliveryFeeKobo?: number;
    geonamesUsername?: string | null;
  }) {
    await ensureShopSettings(this.db);
    await this.db
      .update(shopSettings)
      .set({
        ...(patch.defaultDeliveryFeeKobo !== undefined
          ? { defaultDeliveryFeeKobo: patch.defaultDeliveryFeeKobo }
          : {}),
        ...(patch.geonamesUsername !== undefined
          ? { geonamesUsername: patch.geonamesUsername }
          : {}),
        updatedAt: new Date(),
      })
      .where(eq(shopSettings.id, DEFAULT_SHOP_SETTINGS_ID));
    return this.getRow();
  }
}