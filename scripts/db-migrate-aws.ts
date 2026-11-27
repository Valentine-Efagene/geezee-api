/**
 * Run drizzle-kit migrate against the CDK-provisioned Aurora cluster.
 * Requires: AWS credentials, us-east-1, dev migrate CIDR enabled on Db stack.
 */
import { execSync } from 'node:child_process';
import { resolve } from 'node:path';
import { databaseUrlFromSecret } from './lib/aws-database-url.js';
import { ensureRdsCaBundlePath } from './lib/rds-ca-bundle.js';

const region = process.env.AWS_REGION ?? 'us-east-1';
const stage = process.env.STAGE ?? process.env.GEEZEE_STAGE ?? 'dev';
const clusterId = `geezee-${stage}`;

async function main() {
  const secretArn = process.env.DB_SECRET_ARN;
  if (!secretArn) {
    throw new Error(
      `DB_SECRET_ARN is not set. Deploy Geezee-${stage} and pass the SecretArn output, e.g.\n` +
        `  DB_SECRET_ARN=... STAGE=${stage} npm run db:migrate:aws`,
    );
  }

  const url = await databaseUrlFromSecret(secretArn, region);
  const caBundle = await ensureRdsCaBundlePath();

  console.info(`Migrating cluster "${clusterId}"…`);
  execSync('npx drizzle-kit migrate', {
    stdio: 'inherit',
    cwd: resolve(process.cwd()),
    env: {
      ...process.env,
      DATABASE_URL: url,
      DB_DRIVER: 'postgres',
      NODE_EXTRA_CA_CERTS: caBundle,
    },
  });
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});