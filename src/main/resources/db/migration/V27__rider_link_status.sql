-- All three are about the current link. Links made before this have no issued time.
ALTER TABLE order_deliveries
	ADD COLUMN rider_link_issued_at timestamptz,
	ADD COLUMN rider_link_opened_at timestamptz,
	ADD COLUMN rider_confirmed_at timestamptz;
