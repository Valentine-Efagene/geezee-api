import { z } from 'zod';

export const updateShopSettingsSchema = z.object({
  defaultDeliveryFeeKobo: z.number().int().min(0).optional(),
  geonamesUsername: z.string().max(64).nullable().optional(),
});

export type UpdateShopSettingsDto = z.infer<typeof updateShopSettingsSchema>;