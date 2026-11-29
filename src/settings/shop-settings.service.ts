import { Inject, Injectable } from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { shopSettings } from '../db/schema.js';
import { ensureShopSettings } from '../db/seed-shop-settings.js';

const DEFAULT_SHOP_SETTINGS_ID = 'default';

export type CheckoutSettingsView = {
  defaultDeliveryFeeKobo: number;
};

export type StoreContactView = {
  contactEmail: string | null;
  contactPhone: string | null;
  whatsappNumber: string | null;
  whatsappUrl: string | null;
  instagramUrl: string | null;
  tiktokUrl: string | null;
  facebookUrl: string | null;
  twitterUrl: string | null;
  businessAddress: string | null;
  updatedAt: string;
};

export type AdminShopSettingsView = CheckoutSettingsView &
  StoreContactView & {
    geonamesUsername: string | null;
    defaultDeliveryFeeKobo: number;
  };

function blankToNull(v: string | null | undefined): string | null {
  const t = v?.trim();
  return t ? t : null;
}

function whatsappUrlFromNumber(num: string | null): string | null {
  if (!num) return null;
  const digits = num.replace(/\D/g, '');
  if (!digits) return null;
  return `https://wa.me/${digits}`;
}

@Injectable()
export class ShopSettingsService {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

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

  private toStoreContact(row: typeof shopSettings.$inferSelect): StoreContactView {
    const whatsappNumber = blankToNull(row.whatsappNumber);
    return {
      contactEmail: blankToNull(row.contactEmail),
      contactPhone: blankToNull(row.contactPhone),
      whatsappNumber,
      whatsappUrl: whatsappUrlFromNumber(whatsappNumber),
      instagramUrl: blankToNull(row.instagramUrl),
      tiktokUrl: blankToNull(row.tiktokUrl),
      facebookUrl: blankToNull(row.facebookUrl),
      twitterUrl: blankToNull(row.twitterUrl),
      businessAddress: blankToNull(row.businessAddress),
      updatedAt: row.updatedAt.toISOString(),
    };
  }

  async getStoreContact(): Promise<StoreContactView> {
    const row = await this.getRow();
    return this.toStoreContact(row);
  }

  async getAdminSettings(): Promise<AdminShopSettingsView> {
    const row = await this.getRow();
    return {
      defaultDeliveryFeeKobo: row.defaultDeliveryFeeKobo,
      geonamesUsername: blankToNull(row.geonamesUsername),
      ...this.toStoreContact(row),
    };
  }

  async updateSettings(patch: {
    defaultDeliveryFeeKobo?: number;
    geonamesUsername?: string | null;
    contactEmail?: string | null;
    contactPhone?: string | null;
    whatsappNumber?: string | null;
    instagramUrl?: string | null;
    tiktokUrl?: string | null;
    facebookUrl?: string | null;
    twitterUrl?: string | null;
    businessAddress?: string | null;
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
        ...(patch.contactEmail !== undefined
          ? { contactEmail: blankToNull(patch.contactEmail) }
          : {}),
        ...(patch.contactPhone !== undefined
          ? { contactPhone: blankToNull(patch.contactPhone) }
          : {}),
        ...(patch.whatsappNumber !== undefined
          ? { whatsappNumber: blankToNull(patch.whatsappNumber) }
          : {}),
        ...(patch.instagramUrl !== undefined
          ? { instagramUrl: blankToNull(patch.instagramUrl) }
          : {}),
        ...(patch.tiktokUrl !== undefined
          ? { tiktokUrl: blankToNull(patch.tiktokUrl) }
          : {}),
        ...(patch.facebookUrl !== undefined
          ? { facebookUrl: blankToNull(patch.facebookUrl) }
          : {}),
        ...(patch.twitterUrl !== undefined
          ? { twitterUrl: blankToNull(patch.twitterUrl) }
          : {}),
        ...(patch.businessAddress !== undefined
          ? { businessAddress: blankToNull(patch.businessAddress) }
          : {}),
        updatedAt: new Date(),
      })
      .where(eq(shopSettings.id, DEFAULT_SHOP_SETTINGS_ID));
    return this.getAdminSettings();
  }
}