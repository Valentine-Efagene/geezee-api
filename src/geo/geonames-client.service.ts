import {
  Injectable,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ShopSettingsService } from '../settings/shop-settings.service.js';

const REQUEST_TIMEOUT_MS = 10_000;

export type GeoNamesCityView = {
  name: string;
  geonameId: number;
  latitude: number;
  longitude: number;
};

type GeoNamesCityRow = GeoNamesCityView & { population: number };

type GeoNamesSearchResponse = {
  geonames?: Array<{
    name: string;
    geonameId: number;
    lat: string;
    lng: string;
    population?: number | string;
  }>;
  status?: { message: string; value: number };
};

export function dedupeGeoNamesCitiesByLabel(
  rows: GeoNamesCityRow[],
): GeoNamesCityView[] {
  const byPopulation = [...rows].sort((a, b) => b.population - a.population);
  const byLabel = new Map<string, GeoNamesCityView>();
  for (const row of byPopulation) {
    const key = row.name.trim().toLowerCase();
    if (!key || byLabel.has(key)) continue;
    byLabel.set(key, {
      name: row.name,
      geonameId: row.geonameId,
      latitude: row.latitude,
      longitude: row.longitude,
    });
  }
  return [...byLabel.values()].sort((a, b) => a.name.localeCompare(b.name));
}

export function subdivisionCodeToAdminCode1(subdivisionCode: string): string {
  const trimmed = subdivisionCode.trim();
  const dotIdx = trimmed.lastIndexOf('.');
  if (dotIdx >= 0) return trimmed.slice(dotIdx + 1);
  const dashIdx = trimmed.lastIndexOf('-');
  if (dashIdx >= 0) return trimmed.slice(dashIdx + 1);
  return trimmed;
}

@Injectable()
export class GeoNamesClientService {
  private readonly baseUrl = 'http://api.geonames.org';

  constructor(private readonly shopSettings: ShopSettingsService) {}

  async listCities(
    countryCode: string,
    adminCode1: string,
    maxRows = 1000,
  ): Promise<GeoNamesCityView[]> {
    const username = await this.shopSettings.getGeonamesUsername();
    if (!username) {
      throw new ServiceUnavailableException(
        'GeoNames is not configured (set username in admin shop settings)',
      );
    }

    const params = new URLSearchParams({
      username,
      country: countryCode.trim().toUpperCase(),
      adminCode1: adminCode1.trim(),
      featureClass: 'P',
      maxRows: String(maxRows),
      orderby: 'population',
    });

    const url = `${this.baseUrl}/searchJSON?${params.toString()}`;
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);

    try {
      const res = await fetch(url, { signal: controller.signal });
      if (!res.ok) {
        throw new ServiceUnavailableException('GeoNames request failed');
      }
      const data = (await res.json()) as GeoNamesSearchResponse;
      if (data.status) {
        throw new ServiceUnavailableException(
          data.status.message || 'GeoNames error',
        );
      }
      const rows: GeoNamesCityRow[] = (data.geonames ?? []).map((g) => ({
        name: g.name,
        geonameId: g.geonameId,
        latitude: Number(g.lat),
        longitude: Number(g.lng),
        population: Number(g.population ?? 0),
      }));
      return dedupeGeoNamesCitiesByLabel(rows);
    } catch (error) {
      if (error instanceof ServiceUnavailableException) throw error;
      throw new ServiceUnavailableException('GeoNames is unavailable');
    } finally {
      clearTimeout(timer);
    }
  }
}