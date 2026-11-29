import { z } from 'zod';

const optionalUrl = z
  .string()
  .max(500)
  .url()
  .or(z.literal(''))
  .nullable()
  .optional();

const optionalEmail = z
  .string()
  .max(200)
  .email()
  .or(z.literal(''))
  .nullable()
  .optional();

/** Loose E.164 / Nigerian local (+234…). */
export const phoneSchema = z
  .string()
  .max(24)
  .regex(/^\+?[0-9]{7,15}$/, 'Invalid phone number')
  .or(z.literal(''))
  .nullable()
  .optional();

export const storeContactPatchSchema = z.object({
  defaultDeliveryFeeKobo: z.number().int().min(0).optional(),
  geonamesUsername: z.string().max(64).nullable().optional(),
  contactEmail: optionalEmail,
  contactPhone: phoneSchema,
  whatsappNumber: phoneSchema,
  instagramUrl: optionalUrl,
  tiktokUrl: optionalUrl,
  facebookUrl: optionalUrl,
  twitterUrl: optionalUrl,
  businessAddress: z.string().max(1000).nullable().optional(),
});

export type StoreContactPatchDto = z.infer<typeof storeContactPatchSchema>;