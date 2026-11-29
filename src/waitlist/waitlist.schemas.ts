import { z } from 'zod';
import { phoneSchema } from '../settings/store-contact.schema.js';

export const joinWaitlistSchema = z.object({
  name: z.string().trim().min(1).max(120),
  email: z.string().trim().email().max(200),
  phone: phoneSchema.optional(),
  preferredLength: z.string().trim().max(32).optional(),
});

export type JoinWaitlistDto = z.infer<typeof joinWaitlistSchema>;