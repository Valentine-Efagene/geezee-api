export interface LocationInput {
  country?: string | null;
  city?: string | null;
  state?: string | null;
  address?: string | null;
  latitude?: number | null;
  longitude?: number | null;
}

export interface LocationSnapshot {
  id?: string;
  countryCode?: string | null;
  countryName?: string | null;
  city?: string | null;
  state?: string | null;
  address?: string | null;
  latitude?: number | null;
  longitude?: number | null;
}