-- Back-in-stock alerts. A waitlist row with a variant waits for that variant; one without waits for a coming-soon product.
ALTER TABLE product_waitlist ADD COLUMN variant_id text REFERENCES product_variants(id) ON DELETE CASCADE;
ALTER TABLE product_waitlist ALTER COLUMN name DROP NOT NULL;
DROP INDEX product_waitlist_product_email_uidx;
CREATE UNIQUE INDEX product_waitlist_product_email_uidx ON product_waitlist (product_id, lower(email), coalesce(variant_id, ''));
CREATE INDEX product_waitlist_alerts_idx ON product_waitlist (variant_id) WHERE variant_id IS NOT NULL AND notified_at IS NULL;

-- One review for each product on a delivered order. Shoppers see it once the shop publishes it.
CREATE TABLE product_reviews (
	id text PRIMARY KEY,
	product_id text NOT NULL REFERENCES products(id) ON DELETE CASCADE,
	order_id text NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
	author_name text NOT NULL,
	rating smallint NOT NULL CHECK (rating BETWEEN 1 AND 5),
	body text NOT NULL,
	photos jsonb NOT NULL DEFAULT '[]',
	status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'published', 'rejected')),
	created_at timestamptz NOT NULL DEFAULT now(),
	updated_at timestamptz NOT NULL DEFAULT now(),
	moderated_at timestamptz,
	moderated_by_user_id text,
	UNIQUE (order_id, product_id)
);
CREATE INDEX product_reviews_published_idx ON product_reviews (product_id, created_at DESC) WHERE status = 'published';
CREATE INDEX product_reviews_status_idx ON product_reviews (status, updated_at DESC);

CREATE TABLE wishlist_items (
	user_id text NOT NULL REFERENCES users(id) ON DELETE CASCADE,
	product_id text NOT NULL REFERENCES products(id) ON DELETE CASCADE,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (user_id, product_id)
);

-- Size guide on product pages. Each part is hidden until the owner writes it.
ALTER TABLE shop_settings ADD COLUMN length_guide text, ADD COLUMN density_guide text, ADD COLUMN cap_size_guide text;
