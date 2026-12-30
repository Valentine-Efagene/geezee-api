-- Wrong delivery codes a rider may enter before the link locks. The owner sets it in admin.
ALTER TABLE shop_settings ADD COLUMN delivery_code_max_attempts integer NOT NULL DEFAULT 12
  CHECK (delivery_code_max_attempts BETWEEN 3 AND 20);
