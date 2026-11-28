import { randomUUID } from 'node:crypto';
import { eq } from 'drizzle-orm';
import { LEDGER_CHART } from '../ledger/ledger-chart.data.js';
import { PgEnum, pgEnumCast } from './pg-enum.js';
import { ledgerAccounts } from './schema.js';
import type { DrizzleDb } from './db.module.js';

export async function ensureLedgerChart(db: DrizzleDb): Promise<void> {
  for (const row of LEDGER_CHART) {
    const [existing] = await db
      .select({ id: ledgerAccounts.id })
      .from(ledgerAccounts)
      .where(eq(ledgerAccounts.code, row.code))
      .limit(1);
    if (existing) continue;

    await db.insert(ledgerAccounts).values({
      id: randomUUID(),
      code: row.code,
      name: row.name,
      type: pgEnumCast(PgEnum.ledgerAccountType, row.type),
      sortOrder: row.sortOrder,
      isActive: true,
    });
  }
}