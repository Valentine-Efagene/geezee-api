import { databaseUrlFromSecret } from './lib/aws-database-url.js';

const secretArn = process.env.DB_SECRET_ARN;
if (!secretArn) {
  console.error('DB_SECRET_ARN is required');
  process.exit(1);
}

const url = await databaseUrlFromSecret(secretArn);
process.stdout.write(url);