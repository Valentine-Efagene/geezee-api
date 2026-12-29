-- Null means the state uses shop_settings.default_delivery_fee_kobo.
ALTER TABLE geo_subdivisions ADD COLUMN delivery_fee_kobo integer CHECK (delivery_fee_kobo >= 0);
