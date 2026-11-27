import { PGlite } from '@electric-sql/pglite';
import { drizzle } from 'drizzle-orm/pglite';
import { migrate } from 'drizzle-orm/pglite/migrator';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import * as schema from '../src/db/schema.js';
import type { DrizzleDb } from '../src/db/db.module.js';

const migrationsFolder = join(
  dirname(fileURLToPath(import.meta.url)),
  '../drizzle',
);

export async function createPgliteDb(): Promise<{
  db: DrizzleDb;
  close: () => Promise<void>;
}> {
  const client = new PGlite();
  const db = drizzle(client, { schema });
  await migrate(db, { migrationsFolder });
  return {
    db: db as DrizzleDb,
    close: () => client.close(),
  };
}