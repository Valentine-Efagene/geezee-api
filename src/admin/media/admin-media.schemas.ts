import { z } from 'zod';

const allowedTypes = [
  'image/jpeg',
  'image/png',
  'image/webp',
] as const;

export const uploadUrlSchema = z.object({
  filename: z.string().min(1).max(200),
  contentType: z.enum(allowedTypes),
});

export type UploadUrlDto = z.infer<typeof uploadUrlSchema>;

export const MAX_UPLOAD_BYTES = 8 * 1024 * 1024;