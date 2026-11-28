import { databaseUrlFromSecret } from './lib/aws-database-url.js';

const stage = process.env.STAGE ?? 'dev';
const secretArn =
  process.env.DATABASE_SECRET_ARN ?? process.env.DB_SECRET_ARN ?? `geezee/${stage}/database`;

const url = await databaseUrlFromSecret(secretArn);
process.stdout.write(url);