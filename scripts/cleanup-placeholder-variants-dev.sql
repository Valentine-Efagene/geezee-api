-- Dev/staging: remove legacy ₦1 draft placeholder variants (100 kobo, *-draft SKU).
-- Run: psql $DATABASE_URL -f scripts/cleanup-placeholder-variants-dev.sql

DELETE FROM product_variants
WHERE sku LIKE '%-draft'
  AND label = 'Draft'
  AND price_kobo = 100
  AND stock = 0;