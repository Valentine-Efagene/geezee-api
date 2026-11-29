import { randomBytes } from 'node:crypto';

/** Paystack payment reference (distinct from internal order UUID). */
export function generatePaystackReference(): string {
  return `GZ-${randomBytes(6).toString('hex').toUpperCase()}`;
}