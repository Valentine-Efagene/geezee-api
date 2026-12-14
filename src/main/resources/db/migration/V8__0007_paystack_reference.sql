ALTER TABLE "orders" ADD COLUMN "paystack_reference" text;--> statement-breakpoint
CREATE UNIQUE INDEX "orders_paystack_reference_uidx" ON "orders" USING btree ("paystack_reference");