/**
 * Seed geo countries and Nigerian states on stage Postgres when tables are empty.
 */
import { databaseUrlFromSecret } from './lib/aws-database-url.js';
import { ensureRdsCaBundlePath } from './lib/rds-ca-bundle.js';
import { createDrizzleDb } from '../src/db/create-drizzle.js';
import { seedGeoIfEmpty } from '../src/db/seed-geo.js';
import { seedNgLocalitiesIfEmpty } from '../src/db/seed-ng-localities.js';

const region = process.env.AWS_REGION ?? 'us-east-1';
const stage = process.env.STAGE ?? process.env.GEEZEE_STAGE ?? 'dev';

async function main() {
  const secretArn =
    process.env.DATABASE_SECRET_ARN ?? `geezee/${stage}/database`;

  const url = await databaseUrlFromSecret(secretArn, region);
  const caBundle = await ensureRdsCaBundlePath();

  process.env.DATABASE_URL = url;
  process.env.NODE_EXTRA_CA_CERTS = caBundle;

  const db = createDrizzleDb();
  console.info(`Seeding geo (stage=${stage})…`);
  await seedGeoIfEmpty(db);
  await seedNgLocalitiesIfEmpty(db);
  console.info(
    'Geo seed finished (countries/subdivisions/localities no-op when already present).',
  );
  await db.$client.end();
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});