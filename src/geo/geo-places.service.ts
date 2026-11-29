import { BadRequestException, Inject, Injectable } from '@nestjs/common';
import { and, eq, sql } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { geoCountries, geoLocalities, geoSubdivisions } from '../db/schema.js';
import {
  GeoNamesClientService,
  subdivisionCodeToAdminCode1,
  type GeoNamesCityView,
} from './geonames-client.service.js';

export type GeoSubdivisionView = {
  code: string;
  name: string;
  latitude: number | null;
  longitude: number | null;
};

@Injectable()
export class GeoPlacesService {
  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly geoNames: GeoNamesClientService,
  ) {}

  async listStates(countryCode: string): Promise<GeoSubdivisionView[]> {
    const code = countryCode.trim().toUpperCase();
    const rows = await this.db
      .select()
      .from(geoSubdivisions)
      .where(
        and(
          eq(geoSubdivisions.countryCode, code),
          eq(geoSubdivisions.isActive, true),
        ),
      )
      .orderBy(geoSubdivisions.sortOrder, geoSubdivisions.name);
    return rows.map((s) => ({
      code: s.code,
      name: s.name,
      latitude: s.latitude,
      longitude: s.longitude,
    }));
  }

  async findSubdivision(countryCode: string, subdivisionCode: string) {
    const [row] = await this.db
      .select()
      .from(geoSubdivisions)
      .where(
        and(
          eq(geoSubdivisions.countryCode, countryCode.trim().toUpperCase()),
          eq(geoSubdivisions.code, subdivisionCode.trim()),
          eq(geoSubdivisions.isActive, true),
        ),
      )
      .limit(1);
    return row ?? null;
  }

  async findSubdivisionByName(countryCode: string, subdivisionName: string) {
    const trimmed = subdivisionName.trim();
    if (!trimmed) return null;
    const [row] = await this.db
      .select()
      .from(geoSubdivisions)
      .where(
        and(
          eq(geoSubdivisions.countryCode, countryCode.trim().toUpperCase()),
          eq(geoSubdivisions.isActive, true),
          sql`lower(${geoSubdivisions.name}) = lower(${trimmed})`,
        ),
      )
      .limit(1);
    return row ?? null;
  }

  async assertValidSubdivision(
    countryCode: string,
    state: string,
  ): Promise<GeoSubdivisionView> {
    const trimmed = state.trim();
    const byCode = await this.findSubdivision(countryCode, trimmed);
    if (byCode) {
      return {
        code: byCode.code,
        name: byCode.name,
        latitude: byCode.latitude,
        longitude: byCode.longitude,
      };
    }
    const byName = await this.findSubdivisionByName(countryCode, trimmed);
    if (byName) {
      return {
        code: byName.code,
        name: byName.name,
        latitude: byName.latitude,
        longitude: byName.longitude,
      };
    }
    throw new BadRequestException(
      `Invalid state or region "${state}" for country ${countryCode.toUpperCase()}`,
    );
  }

  async listCities(
    countryCode: string,
    stateCode: string,
  ): Promise<GeoNamesCityView[]> {
    const row =
      (await this.findSubdivision(countryCode, stateCode.trim())) ??
      (await this.findSubdivisionByName(countryCode, stateCode));
    if (!row) {
      throw new BadRequestException(
        `Invalid state or region "${stateCode}" for country ${countryCode.toUpperCase()}`,
      );
    }
    const curated = await this.listCuratedLocalities(row.id);
    if (curated.length > 0) return curated;

    const adminCode1 =
      row.geonamesAdminCode?.trim() ||
      subdivisionCodeToAdminCode1(row.code);
    return this.geoNames.listCities(countryCode, adminCode1);
  }

  private async listCuratedLocalities(
    subdivisionId: string,
  ): Promise<GeoNamesCityView[]> {
    const rows = await this.db
      .select({
        name: geoLocalities.name,
        geonameId: geoLocalities.geonameId,
        latitude: geoLocalities.latitude,
        longitude: geoLocalities.longitude,
      })
      .from(geoLocalities)
      .where(
        and(
          eq(geoLocalities.subdivisionId, subdivisionId),
          eq(geoLocalities.isActive, true),
        ),
      )
      .orderBy(geoLocalities.sortOrder, geoLocalities.name);

    return rows.map((r) => ({
      name: r.name,
      geonameId: r.geonameId ?? 0,
      latitude: r.latitude ?? 0,
      longitude: r.longitude ?? 0,
    }));
  }

  async resolveCountryFields(country: string | null | undefined) {
    if (country == null || !country.trim()) {
      return { countryCode: null as string | null, countryName: null as string | null };
    }

    const trimmed = country.trim();
    if (trimmed.length === 2) {
      const code = trimmed.toUpperCase();
      const [row] = await this.db
        .select()
        .from(geoCountries)
        .where(and(eq(geoCountries.code, code), eq(geoCountries.isActive, true)))
        .limit(1);
      if (row) {
        return { countryCode: row.code, countryName: row.name };
      }
    }

    const [byName] = await this.db
      .select()
      .from(geoCountries)
      .where(
        and(
          eq(geoCountries.isActive, true),
          sql`lower(${geoCountries.name}) = lower(${trimmed})`,
        ),
      )
      .limit(1);
    if (byName) {
      return { countryCode: byName.code, countryName: byName.name };
    }

    return { countryCode: null as string | null, countryName: trimmed };
  }

  async assertValidCountry(country: string) {
    const resolved = await this.resolveCountryFields(country);
    if (!resolved.countryCode) {
      throw new BadRequestException(`Invalid country "${country}"`);
    }
    return { code: resolved.countryCode, name: resolved.countryName! };
  }
}