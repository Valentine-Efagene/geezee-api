ALTER TYPE "public"."delivery_status" ADD VALUE 'returned_to_store';

ALTER TABLE order_delivery_events
	-- Why the shop recorded it. Only the shop sees this; "note" is for the customer.
	ADD COLUMN reason text,
	-- True when it put a mistake right instead of following the last status.
	ADD COLUMN correction boolean NOT NULL DEFAULT false,
	-- After a failed attempt, the day the shop means to try again.
	ADD COLUMN retry_on date;
