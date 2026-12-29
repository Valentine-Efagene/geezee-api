-- Customer code + private rider link when an order goes out for delivery.
ALTER TABLE order_deliveries ADD COLUMN delivery_code text CHECK (delivery_code ~ '^\d{4}$');
ALTER TABLE order_deliveries ADD COLUMN rider_handoff_token_hash text;
ALTER TABLE order_deliveries ADD COLUMN handoff_confirm_attempts integer NOT NULL DEFAULT 0;

CREATE UNIQUE INDEX order_deliveries_rider_handoff_token_hash_uidx
  ON order_deliveries (rider_handoff_token_hash)
  WHERE rider_handoff_token_hash IS NOT NULL;