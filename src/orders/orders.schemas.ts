import { z } from 'zod';

const deliverySchema = z.object({
  country: z.string().min(1),
  state: z.string().min(1),
  city: z.string().min(1),
  address: z.string().min(1),
  latitude: z.number().optional(),
  longitude: z.number().optional(),
});

const lineSchema = z.object({
  variantId: z.string().min(1),
  quantity: z.number().int().positive(),
});

export const checkoutSchema = z.object({
  customerName: z.string().min(1).max(200),
  customerPhone: z.string().min(7).max(32),
  customerEmail: z.string().email(),
  delivery: deliverySchema,
  lines: z.array(lineSchema).min(1),
  idempotencyKey: z.string().min(8).max(64).optional(),
});

export const startPaymentSchema = z.object({
  paymentAccessToken: z.string().min(1),
});

export type CheckoutDto = z.infer<typeof checkoutSchema>;
export type StartPaymentDto = z.infer<typeof startPaymentSchema>;