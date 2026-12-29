CREATE TYPE "public"."refund_method" AS ENUM ('paystack', 'manual_transfer');--> statement-breakpoint
CREATE TYPE "public"."refund_status" AS ENUM ('pending', 'processing', 'processed', 'failed', 'needs_attention');--> statement-breakpoint
ALTER TABLE "order_refunds" ADD COLUMN "method" "refund_method" DEFAULT 'manual_transfer' NOT NULL;--> statement-breakpoint
ALTER TABLE "order_refunds" ADD COLUMN "status" "refund_status" DEFAULT 'processed' NOT NULL;--> statement-breakpoint
ALTER TABLE "order_refunds" ADD COLUMN "net_refund_kobo" integer;--> statement-breakpoint
ALTER TABLE "order_refunds" ADD COLUMN "paystack_refund_id" text;--> statement-breakpoint
ALTER TABLE "order_refunds" ADD COLUMN "paystack_error" text;--> statement-breakpoint
UPDATE "order_refunds" SET "net_refund_kobo" = "product_refund_kobo" + "shipping_refund_kobo" WHERE "net_refund_kobo" IS NULL;--> statement-breakpoint
ALTER TABLE "order_refunds" ALTER COLUMN "net_refund_kobo" SET NOT NULL;--> statement-breakpoint
ALTER TABLE "order_refunds" ALTER COLUMN "journal_entry_id" DROP NOT NULL;--> statement-breakpoint
CREATE UNIQUE INDEX "order_refunds_paystack_refund_id_uidx" ON "order_refunds" ("paystack_refund_id") WHERE "paystack_refund_id" IS NOT NULL;--> statement-breakpoint
CREATE INDEX "order_refunds_status_idx" ON "order_refunds" ("status");