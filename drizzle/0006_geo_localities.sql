CREATE TABLE "geo_localities" (
	"id" text PRIMARY KEY NOT NULL,
	"subdivision_id" text NOT NULL,
	"name" text NOT NULL,
	"geoname_id" integer,
	"latitude" double precision,
	"longitude" double precision,
	"is_active" boolean DEFAULT true NOT NULL,
	"sort_order" integer DEFAULT 0 NOT NULL
);
--> statement-breakpoint
ALTER TABLE "geo_localities" ADD CONSTRAINT "geo_localities_subdivision_id_geo_subdivisions_id_fk" FOREIGN KEY ("subdivision_id") REFERENCES "public"."geo_subdivisions"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE UNIQUE INDEX "geo_localities_subdivision_name_uidx" ON "geo_localities" USING btree ("subdivision_id","name");--> statement-breakpoint
CREATE INDEX "geo_localities_subdivision_active_idx" ON "geo_localities" USING btree ("subdivision_id","is_active");