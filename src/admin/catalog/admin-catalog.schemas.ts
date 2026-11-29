import { z } from 'zod';

const hairTexture = z.enum(['straight', 'wavy', 'curly']);
const laceType = z.enum(['13x4', '13x6', '4x4', '5x5', 'none']);
export const productStatusSchema = z.enum(['draft', 'coming_soon', 'published']);

export const createVariantSchema = z.object({
  sku: z.string().min(1).max(80),
  label: z.string().min(1).max(120),
  length: z.string().max(32).optional(),
  density: z.string().max(32).optional(),
  priceKobo: z.number().int().nonnegative(),
  stock: z.number().int().nonnegative().default(0),
  isDefault: z.boolean().optional(),
});

export const createProductSchema = z.object({
  slug: z
    .string()
    .min(1)
    .max(80)
    .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/),
  name: z.string().min(1).max(200),
  description: z.string().max(5000).optional(),
  careGuide: z.string().max(5000).optional(),
  deliveryInfo: z.string().max(5000).optional(),
  texture: hairTexture,
  colour: z.string().min(1).max(120),
  laceType: laceType,
  isNewSeason: z.boolean().optional(),
  isPublished: z.boolean().optional(),
  status: productStatusSchema.optional(),
  featuredSortOrder: z.number().int().nullable().optional(),
  collectionSlugs: z.array(z.string().min(1)).optional(),
  variants: z.array(createVariantSchema).optional(),
});

export type CreateProductDto = z.infer<typeof createProductSchema>;

export const updateProductSchema = createProductSchema
  .partial()
  .extend({
    slug: z
      .string()
      .min(1)
      .max(80)
      .regex(/^[a-z0-9]+(?:-[a-z0-9]+)*$/)
      .optional(),
    variants: z.array(createVariantSchema).optional(),
  })
  .refine((data) => Object.keys(data).length > 0, {
    message: 'At least one field required',
  });

export type UpdateProductDto = z.infer<typeof updateProductSchema>;

export const patchVariantSchema = createVariantSchema.partial().refine(
  (d) => Object.keys(d).length > 0,
  { message: 'At least one field required' },
);

export type PatchVariantDto = z.infer<typeof patchVariantSchema>;

export const addMediaSchema = z.object({
  url: z.url(),
  alt: z.string().max(200).optional(),
  kind: z.enum(['image', 'video']).default('image'),
  sortOrder: z.number().int().nonnegative().default(0),
});

export type AddMediaDto = z.infer<typeof addMediaSchema>;

export const patchMediaSchema = z
  .object({
    alt: z.string().max(200).optional(),
    sortOrder: z.number().int().nonnegative().optional(),
  })
  .refine((d) => Object.keys(d).length > 0, {
    message: 'At least one field required',
  });

export type PatchMediaDto = z.infer<typeof patchMediaSchema>;

export const reorderMediaSchema = z.object({
  mediaIds: z.array(z.string().min(1)).min(1),
});

export type ReorderMediaDto = z.infer<typeof reorderMediaSchema>;

export const setCollectionsSchema = z.object({
  collectionSlugs: z.array(z.string().min(1)),
});

export type SetCollectionsDto = z.infer<typeof setCollectionsSchema>;