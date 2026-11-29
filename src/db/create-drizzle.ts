import { drizzle } from 'drizzle-orm/node-postgres';
import pg from 'pg';
import * as schema from './schema.js';

function useRdsTls(url: string): boolean {
  return (
    url.includes('rds.amazonaws.com') ||
    /[?&]sslmode=/.test(url)
  );
}

/** pg applies TLS from the URL query string; that can ignore Pool `ssl` and verify the RDS chain. */
function connectionStringWithoutSslQuery(url: string): string {
  try {
    const parsed = new URL(url.replace(/^postgresql:\/\//, 'postgres://'));
    for (const key of ['sslmode', 'sslrootcert', 'sslcert', 'sslkey']) {
      parsed.searchParams.delete(key);
    }
    const withoutQuery =
      parsed.search.length <= 1
        ? parsed.toString().replace(/\?$/, '')
        : parsed.toString();
    return withoutQuery.replace(/^postgres:\/\//, 'postgresql://');
  } catch {
    return url
      .replace(/([?&])(sslmode|sslrootcert|sslcert|sslkey)=[^&]*&?/g, '$1')
      .replace(/[?&]$/, '');
  }
}

function poolNeedsTls(url: string): boolean {
  const isLambda = Boolean(process.env.AWS_LAMBDA_FUNCTION_NAME);
  if (useRdsTls(url)) {
    return true;
  }
  if (!isLambda) {
    return false;
  }
  return !/(localhost|127\.0\.0\.1)/.test(url);
}

export function createDrizzleDb() {
  const url = process.env.DATABASE_URL;
  if (!url) {
    throw new Error('DATABASE_URL is not configured');
  }
  const max = process.env.AWS_LAMBDA_FUNCTION_NAME ? 2 : 5;
  const needsTls = poolNeedsTls(url);
  const pool = new pg.Pool(
    needsTls
      ? {
          connectionString: connectionStringWithoutSslQuery(url),
          max,
          ssl: { rejectUnauthorized: false },
        }
      : { connectionString: url, max },
  );
  return drizzle(pool, { schema });
}

export type DrizzleDb = ReturnType<typeof createDrizzleDb>;