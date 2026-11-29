const LOCALHOST_ORIGIN =
  /^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/i;

/** Public storefront base URL for emails, checkout callbacks, etc. */
export function resolveStoreFrontUrl(corsOrigins: string[]): string {
  const explicit = process.env.STORE_FRONT_URL?.trim();
  if (explicit) return explicit.replace(/\/$/, '');

  const fromCors = corsOrigins.find((o) => !LOCALHOST_ORIGIN.test(o.trim()));
  if (fromCors) return fromCors.replace(/\/$/, '');

  return (corsOrigins[0] ?? 'http://localhost:3000').replace(/\/$/, '');
}

export function resolveEmailLogoUrl(storeFrontUrl: string): string {
  const explicit = process.env.EMAIL_LOGO_URL?.trim();
  if (explicit) return explicit;
  return `${storeFrontUrl}/logo.png`;
}