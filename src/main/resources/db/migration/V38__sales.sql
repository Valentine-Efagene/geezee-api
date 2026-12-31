-- Days are Lagos days and both ends are included.
CREATE TABLE sales (
	id text PRIMARY KEY,
	name text NOT NULL,
	starts_on date NOT NULL,
	ends_on date NOT NULL,
	status text NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'active', 'ended')),
	created_at timestamptz NOT NULL DEFAULT now(),
	updated_at timestamptz NOT NULL DEFAULT now(),
	CHECK (ends_on >= starts_on),
	-- One sale at a time, so there is never a question of which discount wins.
	CONSTRAINT sales_one_at_a_time EXCLUDE USING gist (daterange(starts_on, ends_on, '[]') WITH &&) WHERE (status = 'active')
);

-- No option means every option of the product. No plan means every way to pay.
CREATE TABLE sale_rules (
	sale_id text NOT NULL REFERENCES sales(id) ON DELETE CASCADE,
	product_id text NOT NULL REFERENCES products(id) ON DELETE CASCADE,
	variant_id text REFERENCES product_variants(id) ON DELETE CASCADE,
	plan_id text REFERENCES payment_plans(id) ON DELETE CASCADE,
	percent_bps integer CHECK (percent_bps BETWEEN 1 AND 9999),
	amount_kobo integer CHECK (amount_kobo > 0),
	CHECK (num_nonnulls(percent_bps, amount_kobo) = 1)
);
CREATE UNIQUE INDEX sale_rules_target_idx ON sale_rules (sale_id, product_id, coalesce(variant_id, ''), coalesce(plan_id, ''));
CREATE INDEX sale_rules_product_idx ON sale_rules (product_id);

-- The normal price when the piece was bought in a sale. Null otherwise.
ALTER TABLE order_items ADD COLUMN list_price_kobo integer;

-- What an option costs today when it is paid for this way. The catalogue, quotes and checkout all ask here.
-- A rule for the option beats one for its product, then one for the plan beats one for every plan. The result is in whole
-- naira, and a rule that would leave nothing to pay (the price was lowered since) is ignored.
CREATE FUNCTION variant_price_kobo(variant text, plan text) RETURNS integer LANGUAGE sql STABLE AS $$
	SELECT coalesce((
		SELECT rule.price FROM (
			SELECT CASE WHEN r.percent_bps IS NULL THEN v.price_kobo - r.amount_kobo
				ELSE (v.price_kobo::bigint * (10000 - r.percent_bps) / 10000 / 100 * 100)::integer END AS price
			FROM sale_rules r JOIN sales s ON s.id = r.sale_id
			WHERE r.product_id = v.product_id AND (r.variant_id IS NULL OR r.variant_id = v.id) AND (r.plan_id IS NULL OR r.plan_id = plan)
				AND s.status = 'active' AND (now() AT TIME ZONE 'Africa/Lagos')::date BETWEEN s.starts_on AND s.ends_on
			ORDER BY r.variant_id IS NULL, r.plan_id IS NULL LIMIT 1) rule
		WHERE rule.price > 0), v.price_kobo)
	FROM product_variants v WHERE v.id = variant
$$;

-- The price on the shop: paying in full, or the cheapest way to pre-order what is not in stock.
CREATE FUNCTION variant_shown_price_kobo(variant text) RETURNS integer LANGUAGE sql STABLE AS $$
	SELECT CASE WHEN p.status = 'published' AND v.stock > 0 THEN variant_price_kobo(v.id, 'full')
		ELSE coalesce((SELECT min(variant_price_kobo(v.id, x.id)) FROM payment_plans x WHERE x.kind = 'preorder' AND x.active
			AND (x.all_products OR EXISTS (SELECT 1 FROM payment_plan_products c WHERE c.plan_id = x.id AND c.product_id = p.id))),
			variant_price_kobo(v.id, 'full')) END
	FROM product_variants v JOIN products p ON p.id = v.product_id WHERE v.id = variant
$$;
