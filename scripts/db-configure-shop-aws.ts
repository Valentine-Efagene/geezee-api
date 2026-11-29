/**
 * Patch singleton shop_settings on stage Postgres (GeoNames username, delivery fee).
 */
import { eq } from 'drizzle-orm';
import { createDrizzleDb } from '../src/db/create-drizzle.js';
import { ensureShopSettings } from '../src/db/seed-shop-settings.js';
import { shopSettings } from '../src/db/schema.js';
import { databaseUrlFromSecret } from './lib/aws-database-url.js';
import { ensureRdsCaBundlePath } from './lib/rds-ca-bundle.js';

const region = process.env.AWS_REGION ?? 'us-east-1';
const stage = process.env.STAGE ?? process.env.GEEZEE_STAGE ?? 'dev';

async function main() {
  const geonames = process.env.GEONAMES_USERNAME?.trim();
  const feeRaw = process.env.DEFAULT_DELIVERY_FEE_KOBO?.trim();
  if (!geonames && !feeRaw) {
    throw new Error(
      'Set GEONAMES_USERNAME and/or DEFAULT_DELIVERY_FEE_KOBO (kobo integer)',
    );
  }

  const secretArn =
    process.env.DATABASE_SECRET_ARN ?? `geezee/${stage}/database`;
  const url = await databaseUrlFromSecret(secretArn, region);
  const caBundle = await ensureRdsCaBundlePath();

  process.env.DATABASE_URL = url;
  process.env.NODE_EXTRA_CA_CERTS = caBundle;

  const db = createDrizzleDb();
  await ensureShopSettings(db);

  const patch: {
    geonamesUsername?: string;
    defaultDeliveryFeeKobo?: number;
    updatedAt: Date;
  } = { updatedAt: new Date() };

  if (geonames) {
    patch.geonamesUsername = geonames;
  }
  if (feeRaw) {
    const fee = Number(feeRaw);
    if (!Number.isInteger(fee) || fee < 0) {
      throw new Error('DEFAULT_DELIVERY_FEE_KOBO must be a non-negative integer');
    }
    patch.defaultDeliveryFeeKobo = fee;
  }

  await db
    .update(shopSettings)
    .set(patch)
    .where(eq(shopSettings.id, 'default'));

  console.info(`Shop settings updated (stage=${stage}).`);
  await db.$client.end();
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});