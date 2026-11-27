import { randomUUID } from 'node:crypto';
import { count } from 'drizzle-orm';
import {
  BOOTSTRAP_GEO_COUNTRIES,
  BOOTSTRAP_NG_SUBDIVISIONS,
} from '../geo/geo-seed.data.js';
import { geoCountries, geoSubdivisions } from './schema.js';
import type { DrizzleDb } from './db.module.js';

export async function seedGeoIfEmpty(db: DrizzleDb): Promise<void> {
  const [{ value }] = await db.select({ value: count() }).from(geoCountries);
  if (value > 0) return;

  await db.insert(geoCountries).values(
    BOOTSTRAP_GEO_COUNTRIES.map((c) => ({
      code: c.code,
      name: c.name,
      sortOrder: c.sortOrder ?? 0,
      isActive: true,
    })),
  );

  await db.insert(geoSubdivisions).values(
    BOOTSTRAP_NG_SUBDIVISIONS.map((s, index) => ({
      id: randomUUID(),
      countryCode: s.countryCode,
      code: s.code,
      geonamesAdminCode: s.geonamesAdminCode ?? null,
      name: s.name,
      latitude: s.latitude ?? null,
      longitude: s.longitude ?? null,
      isActive: true,
      sortOrder: s.sortOrder ?? index,
    })),
  );
}