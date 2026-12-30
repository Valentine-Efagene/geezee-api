-- Five wrong delivery codes lock a rider's link, unless the owner chose another number.
ALTER TABLE shop_settings ALTER COLUMN delivery_code_max_attempts SET DEFAULT 5;
UPDATE shop_settings SET delivery_code_max_attempts = 5 WHERE delivery_code_max_attempts = 12;
