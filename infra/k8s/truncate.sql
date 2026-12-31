-- Empties every table except the ones listed, which hold reference data. A new table is emptied unless added here.
do $$
declare names text;
begin
  if current_database() !~ '^geezee_uat(_[0-9]+)?$' then raise exception 'Refusing to empty %', current_database(); end if;
  select string_agg(format('%I.%I', schemaname, tablename), ', ') into names from pg_tables
  where schemaname = 'public' and tablename not in (
    'flyway_schema_history', 'geo_countries', 'geo_subdivisions', 'geo_localities', 'collections', 'shop_pages', 'texture_tiles',
    'payment_plans', 'payment_plan_steps');
  execute 'truncate ' || names || ' restart identity cascade';
end $$;
-- Paying in full is built in. The other plans are the shop's.
delete from payment_plans where kind <> 'full';
-- A shop's own fee per state is a setting, not reference data.
update geo_subdivisions set delivery_fee_kobo = null;
