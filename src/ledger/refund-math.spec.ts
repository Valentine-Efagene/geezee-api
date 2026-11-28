import { describe, expect, it } from 'vitest';
import { computeProductRefundFromDeduction } from './refund-math.js';

describe('computeProductRefundFromDeduction', () => {
  it('applies 10 percent withhold', () => {
    expect(
      computeProductRefundFromDeduction(100_000, {
        kind: 'percent',
        percent: 10,
      }),
    ).toEqual({ productRefundKobo: 90_000, withheldProductKobo: 10_000 });
  });

  it('applies fixed withhold capped at remaining', () => {
    expect(
      computeProductRefundFromDeduction(50_000, {
        kind: 'fixed',
        fixedKobo: 100_000,
      }),
    ).toEqual({ productRefundKobo: 0, withheldProductKobo: 50_000 });
  });
});