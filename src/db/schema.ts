import {
  boolean,
  index,
  integer,
  jsonb,
  pgEnum,
  pgTable,
  primaryKey,
  text,
  timestamp,
} from 'drizzle-orm/pg-core';

export const userRoleEnum = pgEnum('user_role', ['admin', 'user']);
export const hairTextureEnum = pgEnum('hair_texture', [
  'straight',
  'wavy',
  'curly',
]);
export const laceTypeEnum = pgEnum('lace_type', [
  '13x4',
  '13x6',
  '4x4',
  '5x5',
  'none',
]);
export const mediaKindEnum = pgEnum('media_kind', ['image', 'video']);
export const emailTemplateKindEnum = pgEnum('email_template_kind', [
  'layout',
  'message',
]);

export const users = pgTable('users', {
  id: text('id').primaryKey(),
  email: text('email').notNull().unique(),
  passwordHash: text('password_hash').notNull(),
  name: text('name'),
  role: userRoleEnum('role').notNull().default('user'),
  emailVerifiedAt: timestamp('email_verified_at', { withTimezone: true }),
  emailVerificationCodeHash: text('email_verification_code_hash'),
  emailVerificationExpiresAt: timestamp('email_verification_expires_at', {
    withTimezone: true,
  }),
  passwordResetCodeHash: text('password_reset_code_hash'),
  passwordResetExpiresAt: timestamp('password_reset_expires_at', {
    withTimezone: true,
  }),
  createdAt: timestamp('created_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
  updatedAt: timestamp('updated_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
});

/** Opaque refresh tokens for `@nestjs/authentication` (SHA-256 id). */
export const refreshTokens = pgTable(
  'refresh_tokens',
  {
    id: text('id').primaryKey(),
    familyId: text('family_id').notNull(),
    userId: text('user_id').notNull(),
    createdAt: timestamp('created_at', { withTimezone: true }).notNull(),
    expiresAt: timestamp('expires_at', { withTimezone: true }).notNull(),
    familyExpiresAt: timestamp('family_expires_at', {
      withTimezone: true,
    }).notNull(),
    usedAt: timestamp('used_at', { withTimezone: true }),
    revoked: boolean('revoked').notNull().default(false),
    claims: jsonb('claims').$type<Record<string, unknown>>(),
  },
  (table) => [
    index('refresh_tokens_family_id_idx').on(table.familyId),
    index('refresh_tokens_user_id_idx').on(table.userId),
    index('refresh_tokens_family_expires_at_idx').on(table.familyExpiresAt),
  ],
);

export const collections = pgTable('collections', {
  id: text('id').primaryKey(),
  slug: text('slug').notNull().unique(),
  name: text('name').notNull(),
  description: text('description'),
  sortOrder: integer('sort_order').notNull().default(0),
  createdAt: timestamp('created_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
  updatedAt: timestamp('updated_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
});

export const products = pgTable('products', {
  id: text('id').primaryKey(),
  slug: text('slug').notNull().unique(),
  name: text('name').notNull(),
  description: text('description'),
  careGuide: text('care_guide'),
  deliveryInfo: text('delivery_info'),
  texture: hairTextureEnum('texture').notNull(),
  colour: text('colour').notNull(),
  laceType: laceTypeEnum('lace_type').notNull(),
  isNewSeason: boolean('is_new_season').notNull().default(false),
  isPublished: boolean('is_published').notNull().default(true),
  featuredSortOrder: integer('featured_sort_order'),
  createdAt: timestamp('created_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
  updatedAt: timestamp('updated_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
});

export const productVariants = pgTable('product_variants', {
  id: text('id').primaryKey(),
  productId: text('product_id')
    .notNull()
    .references(() => products.id, { onDelete: 'cascade' }),
  sku: text('sku').notNull().unique(),
  label: text('label').notNull(),
  length: text('length'),
  density: text('density'),
  priceKobo: integer('price_kobo').notNull(),
  stock: integer('stock').notNull().default(0),
  isDefault: boolean('is_default').notNull().default(false),
  createdAt: timestamp('created_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
  updatedAt: timestamp('updated_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
});

export const productMedia = pgTable('product_media', {
  id: text('id').primaryKey(),
  productId: text('product_id')
    .notNull()
    .references(() => products.id, { onDelete: 'cascade' }),
  url: text('url').notNull(),
  alt: text('alt'),
  kind: mediaKindEnum('kind').notNull().default('image'),
  sortOrder: integer('sort_order').notNull().default(0),
});

export const productCollections = pgTable(
  'product_collections',
  {
    productId: text('product_id')
      .notNull()
      .references(() => products.id, { onDelete: 'cascade' }),
    collectionId: text('collection_id')
      .notNull()
      .references(() => collections.id, { onDelete: 'cascade' }),
  },
  (t) => [primaryKey({ columns: [t.productId, t.collectionId] })],
);

/** Transactional email bodies + shared layout (Handlebars-style {{vars}}). */
export const emailTemplates = pgTable('email_templates', {
  code: text('code').primaryKey(),
  name: text('name').notNull(),
  description: text('description'),
  kind: emailTemplateKindEnum('kind').notNull(),
  /** Message templates wrap this layout code. */
  layoutCode: text('layout_code'),
  subject: text('subject').notNull().default(''),
  textBody: text('text_body').notNull().default(''),
  htmlBody: text('html_body').notNull().default(''),
  sampleVariables: jsonb('sample_variables')
    .$type<Record<string, string>>()
    .notNull()
    .default({}),
  isSystem: boolean('is_system').notNull().default(true),
  createdAt: timestamp('created_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
  updatedAt: timestamp('updated_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
});

/** Printable HTML documents (receipts, etc.). */
export const documentTemplates = pgTable('document_templates', {
  code: text('code').primaryKey(),
  name: text('name').notNull(),
  description: text('description'),
  htmlTemplate: text('html_template').notNull(),
  cssStyles: text('css_styles'),
  sampleVariables: jsonb('sample_variables')
    .$type<Record<string, string>>()
    .notNull()
    .default({}),
  isSystem: boolean('is_system').notNull().default(true),
  createdAt: timestamp('created_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
  updatedAt: timestamp('updated_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
});

export type User = typeof users.$inferSelect;
export type NewUser = typeof users.$inferInsert;
export type Product = typeof products.$inferSelect;
export type ProductVariant = typeof productVariants.$inferSelect;
export type Collection = typeof collections.$inferSelect;
export type EmailTemplate = typeof emailTemplates.$inferSelect;
export type DocumentTemplate = typeof documentTemplates.$inferSelect;