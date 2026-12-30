-- A customer's request to cancel an order they have paid for. An unpaid order is cancelled straight away and has no row.
CREATE TABLE order_cancellations (
	order_id text PRIMARY KEY REFERENCES orders(id) ON DELETE CASCADE,
	status text NOT NULL DEFAULT 'requested' CHECK (status IN ('requested', 'approved', 'declined')),
	reason text,
	note text,
	requested_at timestamptz NOT NULL DEFAULT now(),
	decided_at timestamptz,
	decided_by_user_id text
);
CREATE INDEX order_cancellations_open_idx ON order_cancellations (requested_at) WHERE status = 'requested';

-- Puts the delivery code in the delivery email. Only while it is still the original, so the owner's wording stays.
UPDATE email_templates
SET text_body = replace(text_body, '{{companyLine}}
', '{{companyLine}}
{{deliveryCodeLine}}
'), updated_at = now()
WHERE code = 'delivery_update' AND text_body = '{{greeting}}

{{statusHeadline}}.
Order {{orderNumber}}

{{note}}

{{riderLine}}
{{companyLine}}
{{pickupLine}}

Track your order: {{trackingUrl}}';

UPDATE email_templates
SET html_body = replace(html_body, '<p style="margin:0 0 16px;">{{companyLine}}</p>
', '<p style="margin:0 0 16px;">{{companyLine}}</p>
<p style="margin:0 0 16px;font-weight:600;">{{deliveryCodeLine}}</p>
'), updated_at = now()
WHERE code = 'delivery_update' AND html_body = '<p style="margin:0 0 16px;">{{greeting}}</p>
<p style="margin:0 0 4px;font-size:18px;font-weight:600;">{{statusHeadline}}</p>
<p style="margin:0 0 16px;color:#78716c;font-size:14px;">Order {{orderNumber}}</p>
<p style="margin:0 0 16px;">{{note}}</p>
<p style="margin:0;">{{riderLine}}</p>
<p style="margin:0 0 16px;">{{companyLine}}</p>
<p style="margin:0 0 16px;">{{pickupLine}}</p>
<p style="margin:0;"><a href="{{trackingUrl}}" style="color:#1c1917;">Track your order</a></p>';
