import { Inject, Injectable } from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import { eq } from 'drizzle-orm';
import { DRIZZLE, type DbTransaction, type DrizzleDb } from '../db/db.module.js';
import { locations } from '../db/schema.js';
import { GeoPlacesService } from '../geo/geo-places.service.js';
import type { LocationInput } from './location.types.js';
import { locationInputHasData, locationEntityToInput } from './location.util.js';

@Injectable()
export class LocationService {
  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly geoPlaces: GeoPlacesService,
  ) {}

  async findInputById(locationId: string | null | undefined) {
    if (!locationId) return null;
    const [entity] = await this.db
      .select()
      .from(locations)
      .where(eq(locations.id, locationId))
      .limit(1);
    return entity ? locationEntityToInput(entity) : null;
  }

  async findById(locationId: string) {
    const [entity] = await this.db
      .select()
      .from(locations)
      .where(eq(locations.id, locationId))
      .limit(1);
    return entity ?? null;
  }

  /** Always creates a new row (order delivery snapshots). */
  async create(
    input: LocationInput | null | undefined,
    tx?: DbTransaction | DrizzleDb,
  ): Promise<string | null> {
    if (!locationInputHasData(input)) {
      return null;
    }

    const normalized = await this.normalizeInput(input!);
    const id = randomUUID();
    const executor = tx ?? this.db;
    await executor.insert(locations).values({ id, ...normalized });
    return id;
  }

  private async normalizeInput(input: LocationInput) {
    const { countryCode, countryName } = await this.geoPlaces.resolveCountryFields(
      input.country ?? null,
    );
    let state = input.state?.trim() || null;
    if (state && countryCode === 'NG' && state.toLowerCase() === 'abuja') {
      state = 'FCT';
    }

    return {
      countryCode,
      countryName,
      city: input.city?.trim() || null,
      state,
      address: input.address?.trim() || null,
      latitude: input.latitude ?? null,
      longitude: input.longitude ?? null,
    };
  }
}