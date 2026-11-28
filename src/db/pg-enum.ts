import { eq, sql, type SQL } from 'drizzle-orm';
import type { AnyColumn } from 'drizzle-orm';
import { resolveDbDriver } from './create-drizzle.js';

/** Postgres enum type names (must match `schema.ts` / migrations). */
export const PgEnum = {
  userRole: 'user_role',
  orderStatus: 'order_status',
  hairTexture: 'hair_texture',
  laceType: 'lace_type',
  mediaKind: 'media_kind',
  emailTemplateKind: 'email_template_kind',
  journalEntryKind: 'journal_entry_kind',
  refundDeductionKind: 'refund_deduction_kind',
  ledgerAccountType: 'ledger_account_type',
} as const;

/**
 * RDS Data API binds strings as `text`. Enum columns need an explicit `::enum` cast.
 */
export function pgEnumCast<T extends string>(pgType: string, value: T): T | SQL {
  if (resolveDbDriver() !== 'aws-data-api') {
    return value;
  }
  return sql`${value}::${sql.raw(pgType)}`;
}

/** `eq()` on enum columns when RDS Data API binds RHS as `text`. */
export function pgEnumEq<C extends AnyColumn>(
  column: C,
  pgType: string,
  value: string,
) {
  if (resolveDbDriver() !== 'aws-data-api') {
    return eq(column, value);
  }
  return eq(column, pgEnumCast(pgType, value));
}

/** Cast selected object fields when using dynamic `.set({ ... })` updates. */
export function castEnumFields<T extends Record<string, unknown>>(
  fields: T,
  mapping: Partial<Record<keyof T, string>>,
): T {
  if (resolveDbDriver() !== 'aws-data-api') {
    return fields;
  }
  const out = { ...fields };
  for (const key of Object.keys(mapping) as (keyof T)[]) {
    const pgType = mapping[key];
    if (!pgType) continue;
    const value = out[key];
    if (typeof value === 'string') {
      (out as Record<string, unknown>)[key as string] = pgEnumCast(
        pgType,
        value,
      );
    }
  }
  return out;
}