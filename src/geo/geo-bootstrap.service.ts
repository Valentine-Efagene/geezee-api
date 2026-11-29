import { Inject, Injectable, type OnModuleInit } from '@nestjs/common';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { seedGeoIfEmpty } from '../db/seed-geo.js';
import { seedNgLocalitiesIfEmpty } from '../db/seed-ng-localities.js';

@Injectable()
export class GeoBootstrapService implements OnModuleInit {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  async onModuleInit(): Promise<void> {
    await seedGeoIfEmpty(this.db);
    await seedNgLocalitiesIfEmpty(this.db);
  }
}