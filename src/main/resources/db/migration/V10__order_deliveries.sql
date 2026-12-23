CREATE TYPE "public"."delivery_status" AS ENUM('preparing', 'shipped', 'out_for_delivery', 'failed', 'delivered');

-- One per paid order, created the first time the shop updates it.
CREATE TABLE "order_deliveries" (
	"order_id" text PRIMARY KEY NOT NULL REFERENCES "orders"("id") ON DELETE CASCADE,
	"status" "delivery_status" NOT NULL,
	"rider_name" text,
	"rider_phone" text,
	"company" text,
	"tracking_number" text,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE "order_delivery_events" (
	"id" text PRIMARY KEY NOT NULL,
	"order_id" text NOT NULL REFERENCES "order_deliveries"("order_id") ON DELETE CASCADE,
	"status" "delivery_status" NOT NULL,
	"note" text,
	"recorded_by_user_id" text REFERENCES "users"("id") ON DELETE SET NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL
);

CREATE INDEX "order_delivery_events_order_id_idx" ON "order_delivery_events" ("order_id", "created_at");
