-- The restocking fee stays unset until the owner decides on one. The conditions are the ones the returns policy already gave.
ALTER TABLE shop_settings ADD COLUMN restocking_percent numeric(5,2) CHECK (restocking_percent BETWEEN 0 AND 100);
ALTER TABLE shop_settings ADD COLUMN return_exclusions text NOT NULL
	DEFAULT E'Opened, worn, installed, or customised units\nItems marked final sale';

-- The returns policy now takes these, and how to reach the shop, from settings. Text the owner has already changed is left alone.
UPDATE shop_pages SET body = replace(replace(replace(body,
	'we cannot accept returns on opened, worn, installed, or customised units, or on items marked final sale.</p>',
	E'we cannot accept returns on:</p>\n<p>{{returnExclusions}}</p>'),
	'We may deduct a restocking fee to cover', 'We may deduct a {{restockingFee}} to cover'),
	'<p>Message us on WhatsApp or reply', '<p>{{messageUs}} or reply')
WHERE slug = 'returns';
