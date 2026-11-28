/**
 * Run drizzle-kit migrate against the stage Postgres (Neon / managed host).
 * Requires: AWS credentials, secret `geezee/{stage}/database` in Secrets Manager.
 */
import { execSync } from 'node:child_process';
import { resolve } from 'node:path';
import { databaseUrlFromSecret } from './lib/aws-database-url.js';
import { ensureRdsCaBundlePath } from './lib/rds-ca-bundle.js';

const region = process.env.AWS_REGION ?? 'us-east-1';
const stage = process.env.STAGE ?? process.env.GEEZEE_STAGE ?? 'dev';

async function main() {
  const secretArn =
    process.env.DATABASE_SECRET_ARN ??
    `geezee/${stage}/database`;

  const url = await databaseUrlFromSecret(secretArn, region);
  const caBundle = await ensureRdsCaBundlePath();

  console.info(`Migrating Postgres (stage=${stage})…`);
  execSync('npx drizzle-kit migrate', {
    stdio: 'inherit',
    cwd: resolve(process.cwd()),
    env: {
      ...process.env,
      DATABASE_URL: url,
      NODE_EXTRA_CA_CERTS: caBundle,
    },
  });
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});