-- Customer-facing contact. Phone and WhatsApp stay empty until the owner sets them in admin.
INSERT INTO shop_settings (id, default_delivery_fee_kobo, contact_email, instagram_url, updated_at)
VALUES ('default', 0, 'Geezeehairs@gmail.com', 'https://www.instagram.com/geezeehairs/', now())
ON CONFLICT (id) DO UPDATE SET
	contact_email = CASE
		WHEN shop_settings.contact_email IS NULL OR btrim(shop_settings.contact_email) = ''
			OR shop_settings.contact_email ILIKE '%geezee.shop%'
		THEN 'Geezeehairs@gmail.com'
		ELSE shop_settings.contact_email
	END,
	instagram_url = CASE
		WHEN shop_settings.instagram_url IS NULL OR btrim(shop_settings.instagram_url) = ''
		THEN 'https://www.instagram.com/geezeehairs/'
		ELSE shop_settings.instagram_url
	END,
	updated_at = now();

-- Drop the unregistered geezee.shop address from stored templates if an older seed wrote it in.
UPDATE email_templates
SET html_body = replace(html_body, 'hello@geezee.shop', '{{supportEmail}}'),
	text_body = replace(text_body, 'hello@geezee.shop', '{{supportEmail}}'),
	updated_at = now()
WHERE html_body LIKE '%geezee.shop%' OR text_body LIKE '%geezee.shop%';

UPDATE document_templates
SET html_template = replace(html_template, 'hello@geezee.shop', '{{supportEmail}}'),
	updated_at = now()
WHERE html_template LIKE '%geezee.shop%';
