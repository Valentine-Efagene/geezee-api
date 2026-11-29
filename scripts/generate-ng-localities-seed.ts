/**
 * Regenerate src/geo/ng-localities.seed.json from GeoNames ADM2 (Nigeria LGAs).
 * Requires GEONAMES_USERNAME (free at geonames.org).
 *
 *   GEONAMES_USERNAME=you npx tsx scripts/generate-ng-localities-seed.ts
 */
import { writeFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { BOOTSTRAP_NG_SUBDIVISIONS } from '../src/geo/geo-seed.data.js';

const username = process.env.GEONAMES_USERNAME?.trim();
if (!username) {
  console.error('Set GEONAMES_USERNAME');
  process.exit(1);
}

type GeoNamesRow = {
  adminCode1: string;
  name: string;
  lat: string;
  lng: string;
  geonameId: number;
};

async function main() {
  const params = new URLSearchParams({
    username,
    country: 'NG',
    featureCode: 'ADM2',
    maxRows: '1000',
    orderby: 'name',
  });
  const url = `http://api.geonames.org/searchJSON?${params.toString()}`;
  const res = await fetch(url);
  if (!res.ok) {
    throw new Error(`GeoNames HTTP ${res.status}`);
  }
  const data = (await res.json()) as {
    geonames?: GeoNamesRow[];
    status?: { message: string };
  };
  if (data.status) {
    throw new Error(data.status.message);
  }

  const byAdmin1 = new Map(
    BOOTSTRAP_NG_SUBDIVISIONS.map((s) => [s.geonamesAdminCode!, s.code]),
  );

  const out: Array<{
    subdivisionCode: string;
    name: string;
    latitude: number;
    longitude: number;
    geonameId: number;
  }> = [];

  for (const g of data.geonames ?? []) {
    const subdivisionCode = byAdmin1.get(g.adminCode1);
    if (!subdivisionCode) continue;
    out.push({
      subdivisionCode,
      name: g.name.trim(),
      latitude: Number(g.lat),
      longitude: Number(g.lng),
      geonameId: g.geonameId,
    });
  }

  out.sort(
    (a, b) =>
      a.subdivisionCode.localeCompare(b.subdivisionCode) ||
      a.name.localeCompare(b.name),
  );

  const root = dirname(fileURLToPath(import.meta.url));
  const target = join(root, '../src/geo/ng-localities.seed.json');
  writeFileSync(target, `${JSON.stringify(out, null, 2)}\n`);
  console.info(`Wrote ${out.length} localities to ${target}`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});