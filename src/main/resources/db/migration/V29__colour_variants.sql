-- Colour moves to each option, and each photo can belong to one colour. A photo with none is for every colour.
-- products.colour stays as the main colour. Everything there now keeps the colour its product had.
ALTER TABLE product_variants ADD COLUMN colour text;
UPDATE product_variants v SET colour = p.colour FROM products p WHERE p.id = v.product_id;
ALTER TABLE product_media ADD COLUMN colour text;
UPDATE product_media m SET colour = p.colour FROM products p WHERE p.id = m.product_id;

-- What was bought, even if the product changes later. Older orders have neither.
ALTER TABLE order_items ADD COLUMN colour text, ADD COLUMN image_url text;

-- Each option as shoppers know it: the colour is only named when the product comes in several, and the photo is its colour's.
CREATE VIEW variant_options AS
SELECT v.id AS variant_id, c.colour,
	CASE WHEN position(lower(c.colour) in lower(v.label)) = 0 AND EXISTS (
			SELECT 1 FROM product_variants o WHERE o.product_id = v.product_id AND lower(coalesce(o.colour, p.colour)) <> lower(c.colour))
		THEN c.colour || ' · ' || v.label ELSE v.label END AS option_label,
	(SELECT m.url FROM product_media m WHERE m.product_id = v.product_id AND m.kind = 'image'
		ORDER BY CASE WHEN m.colour = c.colour THEN 0 WHEN m.colour IS NULL THEN 1 ELSE 2 END, m.sort_order LIMIT 1) AS image_url
FROM product_variants v JOIN products p ON p.id = v.product_id CROSS JOIN LATERAL (SELECT coalesce(v.colour, p.colour) AS colour) c;
