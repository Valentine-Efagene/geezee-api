/** Nigerian states — aligned with qshelter monolith bootstrap. */

export type GeoCountrySeed = { code: string; name: string; sortOrder?: number };
export type GeoSubdivisionSeed = {
  countryCode: string;
  code: string;
  name: string;
  geonamesAdminCode?: string;
  latitude?: number;
  longitude?: number;
  sortOrder?: number;
};

export const BOOTSTRAP_GEO_COUNTRIES: GeoCountrySeed[] = [
  { code: 'NG', name: 'Nigeria', sortOrder: 1 },
];

export const BOOTSTRAP_NG_SUBDIVISIONS: GeoSubdivisionSeed[] = [
  { countryCode: 'NG', code: 'NG-AB', name: 'Abia', geonamesAdminCode: '45' },
  { countryCode: 'NG', code: 'NG-AD', name: 'Adamawa', geonamesAdminCode: '35' },
  { countryCode: 'NG', code: 'NG-AK', name: 'Akwa Ibom', geonamesAdminCode: '21' },
  { countryCode: 'NG', code: 'NG-AN', name: 'Anambra', geonamesAdminCode: '25' },
  { countryCode: 'NG', code: 'NG-BA', name: 'Bauchi', geonamesAdminCode: '46' },
  { countryCode: 'NG', code: 'NG-BY', name: 'Bayelsa', geonamesAdminCode: '52' },
  { countryCode: 'NG', code: 'NG-BE', name: 'Benue', geonamesAdminCode: '26' },
  { countryCode: 'NG', code: 'NG-BO', name: 'Borno', geonamesAdminCode: '27' },
  { countryCode: 'NG', code: 'NG-CR', name: 'Cross River', geonamesAdminCode: '22' },
  { countryCode: 'NG', code: 'NG-DE', name: 'Delta', geonamesAdminCode: '36' },
  { countryCode: 'NG', code: 'NG-EB', name: 'Ebonyi', geonamesAdminCode: '53' },
  { countryCode: 'NG', code: 'NG-ED', name: 'Edo', geonamesAdminCode: '37' },
  { countryCode: 'NG', code: 'NG-EK', name: 'Ekiti', geonamesAdminCode: '54' },
  { countryCode: 'NG', code: 'NG-EN', name: 'Enugu', geonamesAdminCode: '47' },
  { countryCode: 'NG', code: 'NG-FC', name: 'FCT', geonamesAdminCode: '11' },
  { countryCode: 'NG', code: 'NG-GO', name: 'Gombe', geonamesAdminCode: '55' },
  { countryCode: 'NG', code: 'NG-IM', name: 'Imo', geonamesAdminCode: '28' },
  { countryCode: 'NG', code: 'NG-JI', name: 'Jigawa', geonamesAdminCode: '39' },
  { countryCode: 'NG', code: 'NG-KD', name: 'Kaduna', geonamesAdminCode: '23' },
  { countryCode: 'NG', code: 'NG-KN', name: 'Kano', geonamesAdminCode: '29' },
  { countryCode: 'NG', code: 'NG-KT', name: 'Katsina', geonamesAdminCode: '24' },
  { countryCode: 'NG', code: 'NG-KE', name: 'Kebbi', geonamesAdminCode: '40' },
  { countryCode: 'NG', code: 'NG-KO', name: 'Kogi', geonamesAdminCode: '41' },
  { countryCode: 'NG', code: 'NG-KW', name: 'Kwara', geonamesAdminCode: '30' },
  { countryCode: 'NG', code: 'NG-LA', name: 'Lagos', geonamesAdminCode: '05' },
  { countryCode: 'NG', code: 'NG-NA', name: 'Nasarawa', geonamesAdminCode: '56' },
  { countryCode: 'NG', code: 'NG-NI', name: 'Niger', geonamesAdminCode: '31' },
  { countryCode: 'NG', code: 'NG-OG', name: 'Ogun', geonamesAdminCode: '16' },
  { countryCode: 'NG', code: 'NG-ON', name: 'Ondo', geonamesAdminCode: '48' },
  { countryCode: 'NG', code: 'NG-OS', name: 'Osun', geonamesAdminCode: '42' },
  { countryCode: 'NG', code: 'NG-OY', name: 'Oyo', geonamesAdminCode: '32' },
  { countryCode: 'NG', code: 'NG-PL', name: 'Plateau', geonamesAdminCode: '49' },
  { countryCode: 'NG', code: 'NG-RI', name: 'Rivers', geonamesAdminCode: '50' },
  { countryCode: 'NG', code: 'NG-SO', name: 'Sokoto', geonamesAdminCode: '51' },
  { countryCode: 'NG', code: 'NG-TA', name: 'Taraba', geonamesAdminCode: '43' },
  { countryCode: 'NG', code: 'NG-YO', name: 'Yobe', geonamesAdminCode: '44' },
  { countryCode: 'NG', code: 'NG-ZA', name: 'Zamfara', geonamesAdminCode: '57' },
];