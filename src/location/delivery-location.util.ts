import { BadRequestException } from '@nestjs/common';
import type { GeoPlacesService } from '../geo/geo-places.service.js';
// type-only import OK in non-injectable util
import type { LocationInput } from './location.types.js';

export type DeliveryLocationFields = {
  country?: string;
  state?: string;
  city?: string;
  address?: string;
  latitude?: number;
  longitude?: number;
};

export function assertCompleteDeliveryLocation(dto: DeliveryLocationFields): void {
  if (
    !dto.country?.trim() ||
    !dto.state?.trim() ||
    !dto.city?.trim() ||
    !dto.address?.trim()
  ) {
    throw new BadRequestException(
      'Delivery address, country, state, and city/area must all be provided',
    );
  }
}

export async function buildDeliveryLocationInput(
  geoPlaces: GeoPlacesService,
  dto: DeliveryLocationFields,
): Promise<LocationInput> {
  assertCompleteDeliveryLocation(dto);
  const country = await geoPlaces.assertValidCountry(dto.country!);
  const subdivision = await geoPlaces.assertValidSubdivision(
    country.code,
    dto.state!,
  );
  return {
    address: dto.address!.trim(),
    country: country.name,
    state: subdivision.name,
    city: dto.city!.trim(),
    latitude: dto.latitude ?? null,
    longitude: dto.longitude ?? null,
  };
}