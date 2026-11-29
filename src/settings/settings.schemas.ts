import { z } from 'zod';
import { storeContactPatchSchema } from './store-contact.schema.js';

export const updateShopSettingsSchema = storeContactPatchSchema;

export type UpdateShopSettingsDto = z.infer<typeof updateShopSettingsSchema>;