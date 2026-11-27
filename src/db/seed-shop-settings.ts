import { eq } from 'drizzle-orm';
import { shopSettings } from './schema.js';
import type { DrizzleDb } from './db.module.js';

const DEFAULT_SHOP_SETTINGS_ID = 'default';

export async function ensureShopSettings(db: DrizzleDb): Promise<void> {
  const [row] = await db
    .select({ id: shopSettings.id })
    .from(shopSettings)
    .where(eq(shopSettings.id, DEFAULT_SHOP_SETTINGS_ID))
    .limit(1);
  if (row) return;

  await db.insert(shopSettings).values({
    id: DEFAULT_SHOP_SETTINGS_ID,
    defaultDeliveryFeeKobo: 0,
    geonamesUsername: null,
  });
}