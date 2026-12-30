-- Adds the items, subtotal, delivery fee, delivery estimate and a tracking link to the order confirmation email.
-- Each part is only replaced while it is still the original, so wording the owner has changed stays.
UPDATE email_templates
SET text_body = '{{greeting}}

Thanks for your order {{orderNumber}} on {{orderDate}}.

{{orderItems}}

Subtotal: {{subtotalFormatted}}
Delivery: {{deliveryFormatted}}
Total: {{totalFormatted}}

Delivery:
{{deliveryAddress}}
{{deliveryEstimate}}

Track your order: {{trackingUrl}}',
	updated_at = now()
WHERE code = 'order_confirmation' AND text_body = '{{greeting}}

Thanks for your order {{orderNumber}} on {{orderDate}}.
Total: {{totalFormatted}}

Delivery:
{{deliveryAddress}}';

UPDATE email_templates
SET html_body = '<p style="margin:0 0 16px;">{{greeting}}</p>
<p style="margin:0;">Thanks for your order <strong>{{orderNumber}}</strong> on {{orderDate}}.</p>
{{orderItemsHtml}}
<table style="width:100%;margin-top:12px;padding-top:8px;border-top:1px solid #e7e5e4;font-size:14px;"><tr><td style="padding-top:4px;">Subtotal</td><td align="right" style="padding-top:4px;">{{subtotalFormatted}}</td></tr><tr><td style="padding-top:4px;">Delivery</td><td align="right" style="padding-top:4px;">{{deliveryFormatted}}</td></tr><tr><td style="padding-top:4px;font-weight:600;">Total</td><td align="right" style="padding-top:4px;font-weight:600;">{{totalFormatted}}</td></tr></table>
<p style="margin:24px 0 4px;font-size:13px;font-weight:600;color:#78716c;">Delivery</p>
<p style="margin:0;">{{deliveryAddress}}</p>
<p style="margin:4px 0 0;">{{deliveryEstimate}}</p>
<p style="margin:24px 0 0;"><a href="{{trackingUrl}}" style="color:#1c1917;">Track your order</a></p>',
	updated_at = now()
WHERE code = 'order_confirmation' AND html_body = '<p style="margin:0 0 16px;">{{greeting}}</p>
<p style="margin:0 0 16px;">Thanks for your order <strong>{{orderNumber}}</strong> on {{orderDate}}.</p>
<p style="margin:0 0 8px;">Total: <strong>{{totalFormatted}}</strong></p>
<p style="margin:16px 0 4px;font-size:13px;font-weight:600;color:#78716c;">Delivery</p>
<p style="margin:0;">{{deliveryAddress}}</p>
{{orderItemsHtml}}';
