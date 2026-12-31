-- Demo shop for the dev stack only. Safe to run again: nothing you changed is overwritten.
-- Both accounts use the password in infra/k8s/README.md. It works nowhere else.
insert into users(id,email,password_hash,name,role,email_verified_at) values
  ('dev-owner','owner@geezee.test','$scrypt$ln=14,r=8,p=1$Wam/IUK+mIkZ3dPCiA8Xyw$LgVGKIYh8tY4CeY2vFwxjlzuoYTPz/UibHNQ3mIkDcY','Demo Owner','admin',now()),
  ('dev-shopper','shopper@geezee.test','$scrypt$ln=14,r=8,p=1$Wam/IUK+mIkZ3dPCiA8Xyw$LgVGKIYh8tY4CeY2vFwxjlzuoYTPz/UibHNQ3mIkDcY','Ada Shopper','user',now())
  on conflict do nothing;
update shop_settings set pickup_address='12 Admiralty Way, Lekki, Lagos' where id='default' and pickup_address is null;

insert into products(id,slug,name,description,texture,colour,lace_type,is_new_season,is_published,status,featured_sort_order) values
  ('dev-amara','amara-body-wave','Amara body wave','A full, soft body wave with a natural hairline.','wavy','Jet black','13x6',true,true,'published',1),
  ('dev-zainab','zainab-bone-straight','Zainab bone straight','Sleek and straight from root to tip.','straight','Natural black','13x4',false,true,'published',2),
  ('dev-ife','ife-deep-curl','Ife deep curl','Bouncy curls that hold their shape.','curly','Dark brown','5x5',false,true,'published',3),
  ('dev-kemi','kemi-honey-blonde','Kemi honey blonde','Warm honey blonde. The next batch is on its way.','wavy','Honey blonde','13x6',true,true,'coming_soon',4)
  on conflict do nothing;
insert into product_collections(product_id,collection_id) values
  ('dev-amara','c2'),('dev-zainab','c1'),('dev-ife','c1'),('dev-kemi','c2') on conflict do nothing;
insert into product_media(id,product_id,url,alt,sort_order) values
  ('dev-m1','dev-amara','https://images.unsplash.com/photo-1522337360788-8b13dee7a37e?auto=format&fit=crop&w=900&q=80','Amara',0),
  ('dev-m2','dev-zainab','https://images.unsplash.com/photo-1560066984-138dadb4c035?auto=format&fit=crop&w=900&q=80','Zainab',0),
  ('dev-m3','dev-ife','https://images.unsplash.com/photo-1519699047748-de8e457a634e?auto=format&fit=crop&w=900&q=80','Ife',0),
  ('dev-m4','dev-kemi','https://images.unsplash.com/photo-1556228720-195a672e8a03?auto=format&fit=crop&w=900&q=80','Kemi',0)
  on conflict do nothing;
-- Ife's 20" is sold out, and Kemi is not in the shop yet.
insert into product_variants(id,product_id,sku,label,length,density,price_kobo,stock,is_default,colour) values
  ('dev-amara-18','dev-amara','DEV-AMARA-18','18" · 200%','18"','200%',25000000,6,true,'Jet black'),
  ('dev-amara-22','dev-amara','DEV-AMARA-22','22" · 200%','22"','200%',32000000,3,false,'Jet black'),
  ('dev-zainab-20','dev-zainab','DEV-ZAINAB-20','20" · 180%','20"','180%',28000000,5,true,'Natural black'),
  ('dev-ife-16','dev-ife','DEV-IFE-16','16" · 200%','16"','200%',19500000,4,true,'Dark brown'),
  ('dev-ife-20','dev-ife','DEV-IFE-20','20" · 200%','20"','200%',24000000,0,false,'Dark brown'),
  ('dev-kemi-22','dev-kemi','DEV-KEMI-22','22" · 200%','22"','200%',38000000,0,true,'Honey blonde')
  on conflict do nothing;

insert into payment_plans(id,name,kind,active,all_products,grace_days,cancellation_fee_bps) values
  ('dev-3-months','Pay over 2 months','installment',true,true,7,1000)
  on conflict do nothing;
insert into payment_plan_steps(plan_id,position,percent_bps,days_after)
  select 'dev-3-months',s.* from (values (1,4000,0),(2,3000,30),(3,3000,60)) s
  where not exists (select 1 from payment_plan_steps where plan_id='dev-3-months');

-- Ife's 20" and Kemi can be pre-ordered.
insert into payment_plans(id,name,kind,active,all_products,grace_days,cancellation_fee_bps) values
  ('dev-preorder','Pre-order in two parts','preorder',true,true,7,1000)
  on conflict do nothing;
insert into payment_plan_steps(plan_id,position,percent_bps,days_after)
  select 'dev-preorder',s.* from (values (1,5000,0),(2,5000,30)) s
  where not exists (select 1 from payment_plan_steps where plan_id='dev-preorder');

-- A sale for paying in full only, with a bigger one on Amara's 22" however it is paid for. Runs for two weeks from the first setup.
insert into sales(id,name,starts_on,ends_on,status)
  select 'dev-sale','New year sale',today,today+13,'active' from (select (now() at time zone 'Africa/Lagos')::date today) d
  on conflict do nothing;
insert into sale_rules(sale_id,product_id,variant_id,plan_id,percent_bps,amount_kobo)
  select s.id,r.* from sales s,(values
    ('dev-amara',null,'full',1000,null::integer),
    ('dev-zainab',null,'full',null::integer,3000000),
    ('dev-amara','dev-amara-22',null,1500,null)) r
  where s.id='dev-sale' and not exists (select 1 from sale_rules where sale_id='dev-sale');
