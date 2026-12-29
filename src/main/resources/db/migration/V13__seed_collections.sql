-- Default storefront collections (admin form expects classic + elite slugs).
INSERT INTO collections (id, slug, name, sort_order)
VALUES
  ('c1', 'classic', 'Classic', 1),
  ('c2', 'elite', 'Elite', 2)
ON CONFLICT (slug) DO NOTHING;