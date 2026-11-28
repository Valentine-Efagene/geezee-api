export type ProductDeductionInput =
  | { kind: 'none' }
  | { kind: 'percent'; percent: number }
  | { kind: 'fixed'; fixedKobo: number };

/** Withhold restocking from remaining product; payout is integer kobo. */
export function computeProductRefundFromDeduction(
  remainingProductKobo: number,
  deduction: ProductDeductionInput,
): { productRefundKobo: number; withheldProductKobo: number } {
  if (remainingProductKobo <= 0) {
    return { productRefundKobo: 0, withheldProductKobo: 0 };
  }

  if (deduction.kind === 'none') {
    return {
      productRefundKobo: remainingProductKobo,
      withheldProductKobo: 0,
    };
  }

  let withheld = 0;
  if (deduction.kind === 'percent') {
    const pct = Math.min(100, Math.max(0, deduction.percent));
    withheld = Math.floor((remainingProductKobo * pct) / 100);
  } else {
    withheld = Math.min(remainingProductKobo, Math.max(0, deduction.fixedKobo));
  }

  return {
    productRefundKobo: remainingProductKobo - withheld,
    withheldProductKobo: withheld,
  };
}