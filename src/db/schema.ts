import { sql } from 'drizzle-orm';
import {
  boolean,
  doublePrecision,
  index,
  integer,
  jsonb,
  pgEnum,
  pgTable,
  primaryKey,
  text,
  timestamp,
  uniqueIndex,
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
export const orderStatusEnum = pgEnum('order_status', [
  'placed',
  'paid',
  'cancelled',
]);

export const productStatusEnum = pgEnum('product_status', [
  'draft',
  'coming_soon',
  'published',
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
  status: productStatusEnum('status').notNull().default('published'),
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
/** Normalized address row (qshelter-style); owned by orders or future user profiles. */
export const locations = pgTable(
  'locations',
  {
    id: text('id').primaryKey(),
    countryCode: text('country_code'),
    countryName: text('country_name'),
    city: text('city'),
    state: text('state'),
    address: text('address'),
    latitude: doublePrecision('latitude'),
    longitude: doublePrecision('longitude'),
    createdAt: timestamp('created_at', { withTimezone: true })
      .defaultNow()
      .notNull(),
  },
  (table) => [
    index('locations_country_state_city_idx').on(
      table.countryCode,
      table.state,
      table.city,
    ),
  ],
);

export const geoCountries = pgTable('geo_countries', {
  code: text('code').primaryKey(),
  name: text('name').notNull(),
  sortOrder: integer('sort_order').notNull().default(0),
  isActive: boolean('is_active').notNull().default(true),
});

export const geoSubdivisions = pgTable(
  'geo_subdivisions',
  {
    id: text('id').primaryKey(),
    countryCode: text('country_code')
      .notNull()
      .references(() => geoCountries.code),
    code: text('code').notNull(),
    geonamesAdminCode: text('geonames_admin_code'),
    name: text('name').notNull(),
    latitude: doublePrecision('latitude'),
    longitude: doublePrecision('longitude'),
    isActive: boolean('is_active').notNull().default(true),
    sortOrder: integer('sort_order').notNull().default(0),
  },
  (table) => [
    uniqueIndex('geo_subdivisions_country_code_uidx').on(
      table.countryCode,
      table.code,
    ),
    index('geo_subdivisions_country_active_idx').on(
      table.countryCode,
      table.isActive,
    ),
  ],
);

/** Curated cities / LGAs per state; Nigeria is fully seeded; other countries use GeoNames fallback. */
export const geoLocalities = pgTable(
  'geo_localities',
  {
    id: text('id').primaryKey(),
    subdivisionId: text('subdivision_id')
      .notNull()
      .references(() => geoSubdivisions.id, { onDelete: 'cascade' }),
    name: text('name').notNull(),
    geonameId: integer('geoname_id'),
    latitude: doublePrecision('latitude'),
    longitude: doublePrecision('longitude'),
    isActive: boolean('is_active').notNull().default(true),
    sortOrder: integer('sort_order').notNull().default(0),
  },
  (table) => [
    uniqueIndex('geo_localities_subdivision_name_uidx').on(
      table.subdivisionId,
      table.name,
    ),
    index('geo_localities_subdivision_active_idx').on(
      table.subdivisionId,
      table.isActive,
    ),
  ],
);

/** Singleton shop configuration (delivery fee, GeoNames username, etc.). */
export const shopSettings = pgTable('shop_settings', {
  id: text('id').primaryKey(),
  defaultDeliveryFeeKobo: integer('default_delivery_fee_kobo')
    .notNull()
    .default(0),
  geonamesUsername: text('geonames_username'),
  contactEmail: text('contact_email'),
  contactPhone: text('contact_phone'),
  whatsappNumber: text('whatsapp_number'),
  instagramUrl: text('instagram_url'),
  tiktokUrl: text('tiktok_url'),
  facebookUrl: text('facebook_url'),
  twitterUrl: text('twitter_url'),
  businessAddress: text('business_address'),
  updatedAt: timestamp('updated_at', { withTimezone: true })
    .defaultNow()
    .notNull(),
});

export const productWaitlist = pgTable(
  'product_waitlist',
  {
    id: text('id').primaryKey(),
    productId: text('product_id')
      .notNull()
      .references(() => products.id, { onDelete: 'cascade' }),
    name: text('name').notNull(),
    email: text('email').notNull(),
    phone: text('phone'),
    preferredLength: text('preferred_length'),
    createdAt: timestamp('created_at', { withTimezone: true })
      .defaultNow()
      .notNull(),
    notifiedAt: timestamp('notified_at', { withTimezone: true }),
    notifyStatus: text('notify_status'),
    notifyError: text('notify_error'),
  },
  (table) => [
    uniqueIndex('product_waitlist_product_email_uidx').on(
      table.productId,
      sql`lower(${table.email})`,
    ),
    index('product_waitlist_product_id_idx').on(table.productId),
  ],
);

export const orders = pgTable(
  'orders',
  {
    id: text('id').primaryKey(),
    userId: text('user_id').references(() => users.id, { onDelete: 'set null' }),
    status: orderStatusEnum('status').notNull().default('placed'),
    customerName: text('customer_name').notNull(),
    customerPhone: text('customer_phone').notNull(),
    customerEmail: text('customer_email').notNull(),
    deliveryLocationId: text('delivery_location_id')
      .notNull()
      .references(() => locations.id),
    subtotalKobo: integer('subtotal_kobo').notNull(),
    deliveryFeeKobo: integer('delivery_fee_kobo').notNull(),
    totalKobo: integer('total_kobo').notNull(),
    /** Opaque token returned from checkout to start payment without JWT. */
    paymentAccessToken: text('payment_access_token').notNull(),
    paystackReference: text('paystack_reference'),
    paystackTransactionId: text('paystack_transaction_id'),
    paidAt: timestamp('paid_at', { withTimezone: true }),
    checkoutIdempotencyKey: text('checkout_idempotency_key'),
    createdAt: timestamp('created_at', { withTimezone: true })
      .defaultNow()
      .notNull(),
    updatedAt: timestamp('updated_at', { withTimezone: true })
      .defaultNow()
      .notNull(),
  },
  (table) => [
    index('orders_user_id_created_at_idx').on(table.userId, table.createdAt),
    index('orders_status_idx').on(table.status),
    index('orders_customer_phone_idx').on(table.customerPhone),
    uniqueIndex('orders_paystack_reference_uidx').on(table.paystackReference),
  ],
);

export const orderItems = pgTable('order_items', {
  id: text('id').primaryKey(),
  orderId: text('order_id')
    .notNull()
    .references(() => orders.id, { onDelete: 'cascade' }),
  variantId: text('variant_id')
    .notNull()
    .references(() => productVariants.id),
  productName: text('product_name').notNull(),
  variantLabel: text('variant_label').notNull(),
  unitPriceKobo: integer('unit_price_kobo').notNull(),
  quantity: integer('quantity').notNull(),
});

export const paymentWebhookInbox = pgTable(
  'payment_webhook_inbox',
  {
    eventKey: text('event_key').primaryKey(),
    processedAt: timestamp('processed_at', { withTimezone: true })
      .defaultNow()
      .notNull(),
  },
);

export const ledgerAccountTypeEnum = pgEnum('ledger_account_type', [
  'asset',
  'revenue',
  'contra_revenue',
]);

export const journalEntryKindEnum = pgEnum('journal_entry_kind', [
  'order_payment',
  'order_refund',
  'paystack_settlement',
]);

export const refundDeductionKindEnum = pgEnum('refund_deduction_kind', [
  'none',
  'percent',
  'fixed',
]);

export const ledgerAccounts = pgTable(
  'ledger_accounts',
  {
    id: text('id').primaryKey(),
    code: text('code').notNull().unique(),
    name: text('name').notNull(),
    type: ledgerAccountTypeEnum('type').notNull(),
    isActive: boolean('is_active').notNull().default(true),
    sortOrder: integer('sort_order').notNull().default(0),
  },
  (table) => [index('ledger_accounts_type_idx').on(table.type)],
);

export const journalEntries = pgTable(
  'journal_entries',
  {
    id: text('id').primaryKey(),
    reference: text('reference').notNull().unique(),
    kind: journalEntryKindEnum('kind').notNull(),
    postedAt: timestamp('posted_at', { withTimezone: true })
      .defaultNow()
      .notNull(),
    description: text('description'),
    metadata: jsonb('metadata').$type<Record<string, unknown>>(),
  },
  (table) => [index('journal_entries_posted_at_idx').on(table.postedAt)],
);

export const journalLines = pgTable(
  'journal_lines',
  {
    id: text('id').primaryKey(),
    entryId: text('entry_id')
      .notNull()
      .references(() => journalEntries.id, { onDelete: 'cascade' }),
    accountId: text('account_id')
      .notNull()
      .references(() => ledgerAccounts.id),
    debitKobo: integer('debit_kobo').notNull().default(0),
    creditKobo: integer('credit_kobo').notNull().default(0),
  },
  (table) => [
    index('journal_lines_entry_id_idx').on(table.entryId),
    index('journal_lines_account_id_idx').on(table.accountId),
  ],
);

export const orderRefunds = pgTable(
  'order_refunds',
  {
    id: text('id').primaryKey(),
    orderId: text('order_id')
      .notNull()
      .references(() => orders.id),
    productRefundKobo: integer('product_refund_kobo').notNull(),
    shippingRefundKobo: integer('shipping_refund_kobo').notNull(),
    withheldProductKobo: integer('withheld_product_kobo').notNull().default(0),
    deductionKind: refundDeductionKindEnum('deduction_kind')
      .notNull()
      .default('none'),
    deductionValue: integer('deduction_value'),
    journalEntryId: text('journal_entry_id')
      .notNull()
      .references(() => journalEntries.id),
    recordedByUserId: text('recorded_by_user_id').references(() => users.id, {
      onDelete: 'set null',
    }),
    note: text('note'),
    createdAt: timestamp('created_at', { withTimezone: true })
      .defaultNow()
      .notNull(),
  },
  (table) => [index('order_refunds_order_id_idx').on(table.orderId)],
);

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
export type Location = typeof locations.$inferSelect;
export type Order = typeof orders.$inferSelect;
export type OrderItem = typeof orderItems.$inferSelect;
export type ShopSettings = typeof shopSettings.$inferSelect;
export type LedgerAccount = typeof ledgerAccounts.$inferSelect;
export type JournalEntry = typeof journalEntries.$inferSelect;
export type JournalLine = typeof journalLines.$inferSelect;
export type OrderRefund = typeof orderRefunds.$inferSelect;