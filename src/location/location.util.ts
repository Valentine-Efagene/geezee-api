import type { Location } from '../db/schema.js';
import type { LocationInput, LocationSnapshot } from './location.types.js';

export function locationInputHasData(
  input: LocationInput | null | undefined,
): boolean {
  if (!input) return false;
  return Object.values(input).some(
    (value) => value != null && String(value).trim() !== '',
  );
}

export function locationEntityToInput(
  entity: Location | null | undefined,
): LocationInput | null {
  if (!entity) return null;
  return {
    country: entity.countryName ?? entity.countryCode,
    city: entity.city,
    state: entity.state,
    address: entity.address,
    latitude: entity.latitude,
    longitude: entity.longitude,
  };
}

export function locationEntityToSnapshot(
  entity: Location | null | undefined,
): LocationSnapshot | null {
  if (!entity) return null;
  return {
    id: entity.id,
    countryCode: entity.countryCode,
    countryName: entity.countryName,
    city: entity.city,
    state: entity.state,
    address: entity.address,
    latitude: entity.latitude,
    longitude: entity.longitude,
  };
}

export function formatLocationDisplayLine(loc?: Location | null): string {
  if (!loc) return '';

  const address = loc.address?.trim() ?? '';
  const city = loc.city?.trim() ?? '';
  const state = loc.state?.trim() ?? '';
  const country = (loc.countryName ?? loc.countryCode)?.trim() ?? '';

  if (!address) {
    return [city, state, country].filter(Boolean).join(', ');
  }

  const hay = address.toLowerCase();
  const extras = [city, state, country].filter(
    (part) => part && !hay.includes(part.toLowerCase()),
  );
  return extras.length > 0 ? `${address}, ${extras.join(', ')}` : address;
}