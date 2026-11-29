DO $$ BEGIN
  CREATE TYPE "product_status" AS ENUM('draft', 'coming_soon', 'published');
EXCEPTION
  WHEN duplicate_object THEN null;
END $$;

ALTER TABLE "products" ADD COLUMN IF NOT EXISTS "status" "product_status" DEFAULT 'published' NOT NULL;

UPDATE "products"
SET "status" = CASE
  WHEN "is_published" THEN 'published'::product_status
  ELSE 'draft'::product_status
END
WHERE "status" IS DISTINCT FROM CASE
  WHEN "is_published" THEN 'published'::product_status
  ELSE 'draft'::product_status
END;

CREATE TABLE IF NOT EXISTS "product_waitlist" (
  "id" text PRIMARY KEY NOT NULL,
  "product_id" text NOT NULL REFERENCES "products"("id") ON DELETE CASCADE,
  "name" text NOT NULL,
  "email" text NOT NULL,
  "phone" text,
  "preferred_length" text,
  "created_at" timestamp with time zone DEFAULT now() NOT NULL,
  "notified_at" timestamp with time zone,
  "notify_status" text,
  "notify_error" text
);

CREATE UNIQUE INDEX IF NOT EXISTS "product_waitlist_product_email_uidx"
  ON "product_waitlist" ("product_id", lower("email"));

CREATE INDEX IF NOT EXISTS "product_waitlist_product_id_idx" ON "product_waitlist" ("product_id");

ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "contact_email" text;
ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "contact_phone" text;
ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "whatsapp_number" text;
ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "instagram_url" text;
ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "tiktok_url" text;
ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "facebook_url" text;
ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "twitter_url" text;
ALTER TABLE "shop_settings" ADD COLUMN IF NOT EXISTS "business_address" text;

ALTER TABLE "orders" ADD COLUMN IF NOT EXISTS "paid_at" timestamp with time zone;
ALTER TABLE "orders" ADD COLUMN IF NOT EXISTS "checkout_idempotency_key" text;

CREATE UNIQUE INDEX IF NOT EXISTS "orders_checkout_idempotency_uidx"
  ON "orders" ("checkout_idempotency_key")
  WHERE "checkout_idempotency_key" IS NOT NULL;

UPDATE "orders" SET "paid_at" = "updated_at" WHERE "status" = 'paid' AND "paid_at" IS NULL;