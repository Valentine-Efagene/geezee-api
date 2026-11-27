import { Global, Module } from '@nestjs/common';
import { createDrizzleDb, type DrizzleDb } from './create-drizzle.js';

export const DRIZZLE = Symbol('DRIZZLE');
export type { DrizzleDb };

/** What `db.transaction()` hands its callback. */
export type DbTransaction = Parameters<
  Parameters<DrizzleDb['transaction']>[0]
>[0];

@Global()
@Module({
  providers: [
    {
      provide: DRIZZLE,
      useFactory: (): DrizzleDb => createDrizzleDb(),
    },
  ],
  exports: [DRIZZLE],
})
export class DbModule {}