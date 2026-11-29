import { z } from 'zod';

export const createRefundSchema = z
  .object({
    orderId: z.string().uuid(),
    productRefundKobo: z.number().int().min(0).optional(),
    shippingRefundKobo: z.number().int().min(0).default(0),
    productDeductionPercent: z.number().min(0).max(100).optional(),
    productDeductionKobo: z.number().int().min(0).optional(),
    note: z.string().max(2000).optional(),
  })
  .superRefine((data, ctx) => {
    const hasExplicit = data.productRefundKobo !== undefined;
    const hasPct = data.productDeductionPercent !== undefined;
    const hasFixed = data.productDeductionKobo !== undefined;
  const deductionModes = [hasPct, hasFixed].filter(Boolean).length;
    if (hasExplicit && (hasPct || hasFixed)) {
      ctx.addIssue({
        code: 'custom',
        message:
          'Use productRefundKobo or a deduction helper, not both',
        path: ['productRefundKobo'],
      });
    }
    if (deductionModes > 1) {
      ctx.addIssue({
        code: 'custom',
        message: 'Use only one product deduction mode',
      });
    }
    if (
      !hasExplicit &&
      !hasPct &&
      !hasFixed &&
      data.shippingRefundKobo <= 0
    ) {
      ctx.addIssue({
        code: 'custom',
        message:
          'Specify product refund, deduction, or shipping refund',
      });
    }
  });

export type CreateRefundDto = z.infer<typeof createRefundSchema>;

const journalKindSchema = z.enum([
  'order_payment',
  'order_refund',
  'paystack_settlement',
]);

export const financeQuerySchema = z.object({
  all: z
    .union([z.literal('1'), z.literal('true'), z.literal('')])
    .optional()
    .transform((v) => v === '1' || v === 'true'),
  from: z.string().datetime().optional(),
  to: z.string().datetime().optional(),
  limit: z.coerce.number().int().min(1).max(200).optional(),
  kind: journalKindSchema.optional(),
  accountCode: z.string().max(16).optional(),
});

export type FinanceQueryDto = z.infer<typeof financeQuerySchema>;

export function resolveFinanceRange(parsed: FinanceQueryDto) {
  if (parsed.all) {
    return {
      from: undefined as Date | undefined,
      to: undefined as Date | undefined,
      limit: parsed.limit,
    };
  }
  return {
    from: parsed.from ? new Date(parsed.from) : undefined,
    to: parsed.to ? new Date(parsed.to) : undefined,
    limit: parsed.limit,
  };
}