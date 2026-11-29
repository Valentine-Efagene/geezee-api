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

export type PaystackWebhookEvent = {
  event: string;
  data: Record<string, unknown> & {
    id?: number | string;
    reference?: string;
    amount?: number;
    status?: string;
    total_amount?: number;
    effective_amount?: number;
    total_fees?: number;
    total_processed?: number;
  };
};

export function settlementAmountsKobo(
  data: PaystackWebhookEvent['data'] | Record<string, unknown>,
): {
  effectiveAmountKobo: number;
  feesKobo: number;
  processedKobo: number;
} | null {
  const processed = Number(data.total_processed ?? data.total_amount);
  const effective = Number(data.effective_amount);
  const fees = Number(data.total_fees ?? 0);
  if (
    !Number.isFinite(processed) ||
    !Number.isFinite(effective) ||
    processed <= 0 ||
    effective < 0 ||
    fees < 0
  ) {
    return null;
  }
  return {
    effectiveAmountKobo: Math.round(effective),
    feesKobo: Math.round(fees),
    processedKobo: Math.round(processed),
  };
}