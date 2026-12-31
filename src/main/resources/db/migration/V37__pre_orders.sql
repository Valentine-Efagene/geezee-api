-- When a piece was set aside for this order. Null while a pre-order waits for stock.
ALTER TABLE order_items ADD COLUMN allocated_at timestamptz;
UPDATE order_items i SET allocated_at = o.created_at FROM orders o WHERE o.id = i.order_id;
ALTER TABLE order_items ALTER COLUMN allocated_at SET DEFAULT now();
CREATE INDEX order_items_waiting_idx ON order_items (variant_id) WHERE allocated_at IS NULL;

-- Set when a pre-order gets its piece, until the customer has been told.
ALTER TABLE order_items ADD COLUMN tell_arrived boolean NOT NULL DEFAULT false;
CREATE INDEX order_items_tell_idx ON order_items (order_id) WHERE tell_arrived;

-- Whether a product can be pre-ordered while it is sold out or coming soon.
CREATE FUNCTION takes_preorders(product text) RETURNS boolean LANGUAGE sql STABLE AS $$
	SELECT EXISTS (SELECT 1 FROM payment_plans p WHERE p.kind = 'preorder' AND p.active
		AND (p.all_products OR EXISTS (SELECT 1 FROM payment_plan_products x WHERE x.plan_id = p.id AND x.product_id = product)))
$$;
