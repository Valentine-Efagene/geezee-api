import { createHmac, timingSafeEqual } from 'node:crypto';

export function verifyPaystackSignature(
  rawBody: Buffer,
  signatureHeader: string | undefined,
  secretKey: string,
): boolean {
  if (!signatureHeader?.trim()) return false;
  const hash = createHmac('sha512', secretKey).update(rawBody).digest('hex');
  const expected = Buffer.from(hash, 'utf8');
  const actual = Buffer.from(signatureHeader.trim(), 'utf8');
  if (expected.length !== actual.length) return false;
  return timingSafeEqual(expected, actual);
}

export type PaystackChargeEvent = {
  event: string;
  data: {
    id: number;
    reference: string;
    amount: number;
    status: string;
    customer?: { email?: string };
  };
};