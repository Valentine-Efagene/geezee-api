-- What a live shop already has and the migrations do not bring to an empty database. Safe to run again.
insert into geo_countries(code,name) values ('NG','Nigeria') on conflict do nothing;
insert into geo_subdivisions(id,country_code,code,name)
  values ('ng-la','NG','LA','Lagos'),('ng-oy','NG','OY','Oyo') on conflict do nothing;
insert into geo_localities(id,subdivision_id,name,geoname_id,latitude,longitude)
  values ('lekki','ng-la','Lekki',1,6.44,3.47),('ikeja','ng-la','Ikeja',2,6.6,3.35),('ibadan','ng-oy','Ibadan',3,7.38,3.9)
  on conflict do nothing;
insert into collections(id,slug,name,sort_order)
  values ('c1','classic','Classic',1),('c2','elite','Elite',2) on conflict do nothing;
-- As V18 leaves it.
insert into shop_settings(id,default_delivery_fee_kobo,contact_email,instagram_url)
  values ('default',0,'Geezeehairs@gmail.com','https://www.instagram.com/geezeehairs/') on conflict do nothing;
