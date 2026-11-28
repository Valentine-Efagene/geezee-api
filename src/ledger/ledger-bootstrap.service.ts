import { Inject, Injectable, type OnModuleInit } from '@nestjs/common';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { ensureLedgerChart } from '../db/seed-ledger.js';
import { LedgerService } from './ledger.service.js';

@Injectable()
export class LedgerBootstrapService implements OnModuleInit {
  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly ledger: LedgerService,
  ) {}

  async onModuleInit(): Promise<void> {
    await ensureLedgerChart(this.db);
    await this.ledger.warmAccountCache();
  }
}