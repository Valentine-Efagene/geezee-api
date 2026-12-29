-- Existing customers may have no phone; new sign-ups store one. Checkout still requires a number.
ALTER TABLE "users" ADD COLUMN IF NOT EXISTS "phone" text;

CREATE TABLE IF NOT EXISTS "customer_addresses" (
	"id" text PRIMARY KEY NOT NULL,
	"user_id" text NOT NULL,
	"recipient_first_name" text NOT NULL,
	"recipient_last_name" text NOT NULL,
	"phone" text NOT NULL,
	"whatsapp_number" text,
	"state" text NOT NULL,
	"city" text NOT NULL,
	"address" text NOT NULL,
	"landmark" text,
	"is_default" boolean DEFAULT false NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
ALTER TABLE "customer_addresses" ADD CONSTRAINT "customer_addresses_user_id_users_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."users"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
CREATE INDEX IF NOT EXISTS "customer_addresses_user_id_idx" ON "customer_addresses" USING btree ("user_id");
--> statement-breakpoint
CREATE UNIQUE INDEX IF NOT EXISTS "customer_addresses_one_default_uidx" ON "customer_addresses" USING btree ("user_id") WHERE "is_default";

-- Snapshot of the delivery contact at order time. Later address-book edits do not change these rows.
ALTER TABLE "locations" ADD COLUMN IF NOT EXISTS "recipient_first_name" text;
--> statement-breakpoint
ALTER TABLE "locations" ADD COLUMN IF NOT EXISTS "recipient_last_name" text;
--> statement-breakpoint
ALTER TABLE "locations" ADD COLUMN IF NOT EXISTS "phone" text;
--> statement-breakpoint
ALTER TABLE "locations" ADD COLUMN IF NOT EXISTS "whatsapp_number" text;
--> statement-breakpoint
ALTER TABLE "locations" ADD COLUMN IF NOT EXISTS "landmark" text;
