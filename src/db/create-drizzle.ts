import { drizzle } from 'drizzle-orm/node-postgres';
import pg from 'pg';
import * as schema from './schema.js';

function useRdsTls(url: string): boolean {
  return (
    url.includes('rds.amazonaws.com') ||
    /[?&]sslmode=require/.test(url)
  );
}

export function createDrizzleDb() {
  const url = process.env.DATABASE_URL;
  if (!url) {
    throw new Error('DATABASE_URL is not configured');
  }
  const pool = new pg.Pool({
    connectionString: url,
    max: process.env.AWS_LAMBDA_FUNCTION_NAME ? 2 : 5,
    ssl: useRdsTls(url) ? { rejectUnauthorized: false } : undefined,
  });
  return drizzle(pool, { schema });
}

export type DrizzleDb = ReturnType<typeof createDrizzleDb>;