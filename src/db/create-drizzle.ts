import { drizzle as drizzleDataApi } from 'drizzle-orm/aws-data-api/pg';
import { createResilientRdsDataClient } from './resilient-rds-data-client.js';
import { drizzle as drizzlePg } from 'drizzle-orm/node-postgres';
import pg from 'pg';
import * as schema from './schema.js';

export type DbDriver = 'postgres' | 'aws-data-api';

export function resolveDbDriver(): DbDriver {
  const explicit = process.env.DB_DRIVER;
  if (explicit === 'aws-data-api' || explicit === 'postgres') {
    return explicit;
  }
  return 'postgres';
}

export function createDrizzleDb() {
  const driver = resolveDbDriver();

  if (driver === 'aws-data-api') {
    const database = process.env.DB_NAME;
    const resourceArn = process.env.DB_CLUSTER_ARN;
    const secretArn = process.env.DB_SECRET_ARN;
    if (!database || !resourceArn || !secretArn) {
      throw new Error(
        'DB_NAME, DB_CLUSTER_ARN, and DB_SECRET_ARN are required when DB_DRIVER=aws-data-api',
      );
    }
    const client = createResilientRdsDataClient();
    return drizzleDataApi(client, { database, resourceArn, secretArn, schema });
  }

  const url = process.env.DATABASE_URL;
  if (!url) {
    throw new Error('DATABASE_URL is not configured');
  }
  const pool = new pg.Pool({ connectionString: url, max: 5 });
  return drizzlePg(pool, { schema });
}

export type DrizzleDb = ReturnType<typeof createDrizzleDb>;