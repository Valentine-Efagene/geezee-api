import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { and, count, eq } from 'drizzle-orm';
import { geoLocalities, geoSubdivisions } from './schema.js';
import type { DrizzleDb } from './db.module.js';

const seedDir = dirname(fileURLToPath(import.meta.url));

type NgLocalitySeedRow = {
  subdivisionCode: string;
  name: string;
  latitude?: number;
  longitude?: number;
  geonameId?: number;
};

/** Idempotent: inserts Nigerian LGAs when geo_localities has no NG rows yet. */
export async function seedNgLocalitiesIfEmpty(db: DrizzleDb): Promise<void> {
  const [{ value: ngLocalityCount }] = await db
    .select({ value: count() })
    .from(geoLocalities)
    .innerJoin(
      geoSubdivisions,
      eq(geoLocalities.subdivisionId, geoSubdivisions.id),
    )
    .where(
      and(
        eq(geoSubdivisions.countryCode, 'NG'),
        eq(geoLocalities.isActive, true),
      ),
    );

  if (ngLocalityCount > 0) return;

  const subdivisions = await db
    .select({
      id: geoSubdivisions.id,
      code: geoSubdivisions.code,
    })
    .from(geoSubdivisions)
    .where(
      and(eq(geoSubdivisions.countryCode, 'NG'), eq(geoSubdivisions.isActive, true)),
    );

  const subdivisionIdByCode = new Map(
    subdivisions.map((s) => [s.code, s.id] as const),
  );

  const ngLocalitiesSeed = JSON.parse(
    readFileSync(join(seedDir, '../geo/ng-localities.seed.json'), 'utf8'),
  ) as NgLocalitySeedRow[];

  const rows = ngLocalitiesSeed
    .map((row, index) => {
      const subdivisionId = subdivisionIdByCode.get(row.subdivisionCode);
      if (!subdivisionId) return null;
      return {
        id: randomUUID(),
        subdivisionId,
        name: row.name,
        geonameId: row.geonameId ?? null,
        latitude: row.latitude ?? null,
        longitude: row.longitude ?? null,
        isActive: true,
        sortOrder: index,
      };
    })
    .filter((row): row is NonNullable<typeof row> => row != null);

  if (rows.length === 0) return;

  const batchSize = 200;
  for (let i = 0; i < rows.length; i += batchSize) {
    await db.insert(geoLocalities).values(rows.slice(i, i + batchSize));
  }
}