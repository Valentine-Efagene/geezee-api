ALTER TABLE order_cancellations
	-- Set when the shop cancels, not the customer. Only the shop sees it. "decided_by_user_id" says who.
	ADD COLUMN shop_reason text;
