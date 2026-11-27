import { Global, Module } from '@nestjs/common';
import { createDrizzleDb, type DrizzleDb } from './create-drizzle.js';

export const DRIZZLE = Symbol('DRIZZLE');
export type { DrizzleDb };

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