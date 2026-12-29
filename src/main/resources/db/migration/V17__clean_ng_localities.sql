-- Production already has V14 seed data. Drop duplicate LGA spellings, strip "Local Government Area",
-- and remap any saved city names so existing orders and addresses keep working.

CREATE TEMP TABLE lga_rename (
	old_name text NOT NULL,
	new_name text NOT NULL
);

INSERT INTO lga_rename (old_name, new_name) VALUES
	('Ifako-Ijaiye Local Government Area', 'Ifako-Ijaiye'),
	('Ifako/Ijaye', 'Ifako-Ijaiye'),
	('Ifako-Ijaiye', 'Ifako-Ijaiye'),
	('Oshodi-Isolo Local Government Area', 'Oshodi-Isolo'),
	('Oshodi/Isolo', 'Oshodi-Isolo'),
	('Oshodi-Isolo', 'Oshodi-Isolo'),
	('Lagos Island Local Government Area', 'Lagos Island'),
	('Lagos Mainland Local Government Area', 'Lagos Mainland'),
	('Buruku Local Government Area', 'Buruku'),
	('Makurdi Local Government Area', 'Makurdi'),
	('Markurdi', 'Makurdi'),
	('Makurdi', 'Makurdi'),
	('Mbaitoli Local Government Area', 'Mbaitoli'),
	('Mbatoli', 'Mbaitoli'),
	('Mbaitoli', 'Mbaitoli'),
	('Koko-Besse', 'Koko/Besse'),
	('Koko/Besse Local Government Area', 'Koko/Besse'),
	('Koko/Besse', 'Koko/Besse'),
	('Yauri Local Government Area', 'Yauri'),
	('Yauri', 'Yauri'),
	('Bursari Local Government Area', 'Bursari'),
	('Borsari', 'Bursari'),
	('Bursari', 'Bursari'),
	('Isiala Ngwa North Local Government Area', 'Isiala Ngwa North'),
	('Isiala-Ngwa North', 'Isiala Ngwa North'),
	('Isiala Ngwa North', 'Isiala Ngwa North'),
	('Isiala Ngwa South Local Government Area', 'Isiala Ngwa South'),
	('Isiala-Ngwa South', 'Isiala Ngwa South'),
	('Isiala Ngwa South', 'Isiala Ngwa South'),
	('Ogu Bolo', 'Ogu/Bolo'),
	('Ogu/Bolo Local Government Area', 'Ogu/Bolo'),
	('Ogu/Bolo', 'Ogu/Bolo');

UPDATE locations loc
SET city = r.new_name
FROM lga_rename r
WHERE loc.city IS NOT NULL AND lower(loc.city) = lower(r.old_name) AND loc.city IS DISTINCT FROM r.new_name;

UPDATE customer_addresses addr
SET city = r.new_name, updated_at = now()
FROM lga_rename r
WHERE lower(addr.city) = lower(r.old_name) AND addr.city IS DISTINCT FROM r.new_name;

-- Keep one row per LGA: prefer the clean name, otherwise the oldest id.
WITH ranked AS (
	SELECT loc.id,
		r.new_name,
		row_number() OVER (
			PARTITION BY loc.subdivision_id, r.new_name
			ORDER BY (loc.name = r.new_name) DESC, loc.id
		) AS rn
	FROM geo_localities loc
	JOIN lga_rename r ON lower(loc.name) = lower(r.old_name)
)
DELETE FROM geo_localities loc
USING ranked
WHERE loc.id = ranked.id AND ranked.rn > 1;

UPDATE geo_localities loc
SET name = r.new_name
FROM lga_rename r
WHERE lower(loc.name) = lower(r.old_name) AND loc.name IS DISTINCT FROM r.new_name;

-- Any leftover suffix that was not in a duplicate pair.
UPDATE geo_localities
SET name = trim(regexp_replace(name, '\s+Local Government Area$', '', 'i'))
WHERE name ~* '\s+Local Government Area$';

UPDATE locations
SET city = trim(regexp_replace(city, '\s+Local Government Area$', '', 'i'))
WHERE city ~* '\s+Local Government Area$';

UPDATE customer_addresses
SET city = trim(regexp_replace(city, '\s+Local Government Area$', '', 'i')), updated_at = now()
WHERE city ~* '\s+Local Government Area$';

DROP TABLE lga_rename;
