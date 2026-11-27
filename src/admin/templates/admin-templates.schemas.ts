import { z } from 'zod';

export const previewVariablesSchema = z.object({
  variables: z.record(z.string(), z.string()).optional(),
});

export type PreviewVariablesDto = z.infer<typeof previewVariablesSchema>;

export const patchEmailTemplateSchema = z.object({
  name: z.string().min(1).max(200).optional(),
  description: z.string().max(2000).optional(),
  subject: z.string().max(500).optional(),
  textBody: z.string().max(100_000).optional(),
  htmlBody: z.string().max(200_000).optional(),
  sampleVariables: z.record(z.string(), z.string()).optional(),
});

export type PatchEmailTemplateDto = z.infer<typeof patchEmailTemplateSchema>;

export const patchDocumentTemplateSchema = z.object({
  name: z.string().min(1).max(200).optional(),
  description: z.string().max(2000).optional(),
  htmlTemplate: z.string().max(200_000).optional(),
  cssStyles: z.string().max(100_000).optional(),
  sampleVariables: z.record(z.string(), z.string()).optional(),
});

export type PatchDocumentTemplateDto = z.infer<typeof patchDocumentTemplateSchema>;