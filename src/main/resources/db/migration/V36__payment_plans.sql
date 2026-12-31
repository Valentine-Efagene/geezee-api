CREATE TABLE payment_plans (
	id text PRIMARY KEY,
	name text NOT NULL,
	kind text NOT NULL CHECK (kind IN ('full', 'installment', 'preorder')),
	active boolean NOT NULL DEFAULT true,
	-- When false, only the products in payment_plan_products.
	all_products boolean NOT NULL DEFAULT true,
	-- Days a payment may be late before the shop is asked to cancel.
	grace_days integer NOT NULL DEFAULT 0 CHECK (grace_days BETWEEN 0 AND 365),
	-- Kept from what was paid when the customer cancels or stops paying. In hundredths of a percent.
	cancellation_fee_bps integer NOT NULL DEFAULT 0 CHECK (cancellation_fee_bps BETWEEN 0 AND 10000),
	created_at timestamptz NOT NULL DEFAULT now(),
	updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX payment_plans_one_full ON payment_plans (kind) WHERE kind = 'full';

-- The percentages of a plan add up to 10000. Position 1 is the down payment, or a pre-order's threshold.
CREATE TABLE payment_plan_steps (
	plan_id text NOT NULL REFERENCES payment_plans(id) ON DELETE CASCADE,
	position integer NOT NULL CHECK (position > 0),
	percent_bps integer NOT NULL CHECK (percent_bps BETWEEN 1 AND 10000),
	days_after integer NOT NULL CHECK (days_after >= 0),
	PRIMARY KEY (plan_id, position)
);

CREATE TABLE payment_plan_products (
	plan_id text NOT NULL REFERENCES payment_plans(id) ON DELETE CASCADE,
	product_id text NOT NULL REFERENCES products(id) ON DELETE CASCADE,
	PRIMARY KEY (plan_id, product_id)
);
CREATE INDEX payment_plan_products_product_idx ON payment_plan_products (product_id);

INSERT INTO payment_plans (id, name, kind) VALUES ('full', 'Pay in full', 'full');
INSERT INTO payment_plan_steps (plan_id, position, percent_bps, days_after) VALUES ('full', 1, 10000, 0);

-- The plan's terms are copied, so changing a plan never changes an order that was placed with it.
ALTER TABLE orders
	ADD COLUMN payment_plan_id text REFERENCES payment_plans(id) ON DELETE SET NULL,
	ADD COLUMN plan_name text NOT NULL DEFAULT 'Pay in full',
	ADD COLUMN plan_kind text NOT NULL DEFAULT 'full' CHECK (plan_kind IN ('full', 'installment', 'preorder')),
	ADD COLUMN plan_grace_days integer NOT NULL DEFAULT 0,
	ADD COLUMN plan_fee_bps integer NOT NULL DEFAULT 0,
	-- Set when a part-paid order is cancelled. 0 when nothing was kept.
	ADD COLUMN cancellation_fee_kobo integer CHECK (cancellation_fee_kobo >= 0);
UPDATE orders SET payment_plan_id = 'full';
CREATE INDEX orders_part_paid_idx ON orders (id) WHERE status = 'part_paid';

-- What is due and when. Orders paid in full have none.
CREATE TABLE order_installments (
	order_id text NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
	position integer NOT NULL CHECK (position > 0),
	amount_kobo integer NOT NULL CHECK (amount_kobo > 0),
	days_after integer NOT NULL CHECK (days_after >= 0),
	-- A Lagos calendar day, counted from the first payment. Null until then.
	due_on date,
	paid_at timestamptz,
	-- The last reminder sent: 1 before it is due, 2 on the day, 3 once late.
	reminded smallint NOT NULL DEFAULT 0,
	PRIMARY KEY (order_id, position)
);
CREATE INDEX order_installments_due_idx ON order_installments (due_on) WHERE paid_at IS NULL;

-- One row for each Paystack payment link. For an order paid in full, the id is the order's id.
CREATE TABLE order_payments (
	id text PRIMARY KEY,
	order_id text NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
	reference text NOT NULL UNIQUE,
	amount_kobo integer NOT NULL CHECK (amount_kobo > 0),
	paystack_transaction_id text,
	paystack_fee_kobo integer CHECK (paystack_fee_kobo >= 0),
	-- Null while nobody has paid on this link.
	paid_at timestamptz,
	created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX order_payments_order_idx ON order_payments (order_id);
CREATE UNIQUE INDEX order_payments_transaction_idx ON order_payments (paystack_transaction_id) WHERE paystack_transaction_id IS NOT NULL;

INSERT INTO order_payments (id, order_id, reference, amount_kobo, paystack_transaction_id, paystack_fee_kobo, paid_at, created_at)
SELECT id, id, coalesce(nullif(trim(paystack_reference), ''), id), total_kobo, nullif(trim(paystack_transaction_id), ''), paystack_fee_kobo,
	coalesce(paid_at, updated_at), created_at
FROM orders WHERE status = 'paid' AND total_kobo > 0
ON CONFLICT DO NOTHING;

-- Paystack refunds one payment at a time. Null for a bank transfer.
ALTER TABLE order_refunds ADD COLUMN payment_id text REFERENCES order_payments(id);
UPDATE order_refunds r SET payment_id = p.id FROM order_payments p WHERE p.id = r.order_id AND r.method = 'paystack';
CREATE INDEX order_refunds_payment_idx ON order_refunds (payment_id);
