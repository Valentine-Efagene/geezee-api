ALTER TYPE "public"."delivery_status" ADD VALUE 'ready_for_pickup';
ALTER TYPE "public"."delivery_status" ADD VALUE 'picked_up';

-- A pickup order has no delivery address.
ALTER TABLE "orders" ADD COLUMN "pickup" boolean DEFAULT false NOT NULL;
ALTER TABLE "orders" ALTER COLUMN "delivery_location_id" DROP NOT NULL;
ALTER TABLE "orders" ADD CONSTRAINT "orders_pickup_or_address_check" CHECK ("pickup" OR "delivery_location_id" IS NOT NULL);

-- Pickup is offered at checkout while this is filled in.
ALTER TABLE "shop_settings" ADD COLUMN "pickup_address" text;
