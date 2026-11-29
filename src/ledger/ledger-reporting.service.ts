import { Inject, Injectable } from '@nestjs/common';
import { and, desc, eq, gte, inArray, lte, sql } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import {
  journalEntries,
  journalLines,
  ledgerAccounts,
  orderRefunds,
  orders,
} from '../db/schema.js';
import { LEDGER_ACCOUNT_CODES } from './ledger-chart.data.js';

@Injectable()
export class LedgerReportingService {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  private periodFilter(from?: Date, to?: Date) {
    const clauses = [];
    if (from) {
      clauses.push(gte(journalEntries.postedAt, from));
    }
    if (to) {
      clauses.push(lte(journalEntries.postedAt, to));
    }
    return clauses.length ? and(...clauses) : undefined;
  }

  async accountBalanceKobo(accountCode: string, from?: Date, to?: Date) {
    const period = this.periodFilter(from, to);
    const [row] = await this.db
      .select({
        debits: sql<number>`coalesce(sum(${journalLines.debitKobo}), 0)::int`,
        credits: sql<number>`coalesce(sum(${journalLines.creditKobo}), 0)::int`,
      })
      .from(journalLines)
      .innerJoin(
        ledgerAccounts,
        eq(journalLines.accountId, ledgerAccounts.id),
      )
      .innerJoin(
        journalEntries,
        eq(journalLines.entryId, journalEntries.id),
      )
      .where(
        period
          ? and(eq(ledgerAccounts.code, accountCode), period)
          : eq(ledgerAccounts.code, accountCode),
      );
    const debits = Number(row?.debits ?? 0);
    const credits = Number(row?.credits ?? 0);
    const [acct] = await this.db
      .select({ type: ledgerAccounts.type })
      .from(ledgerAccounts)
      .where(eq(ledgerAccounts.code, accountCode))
      .limit(1);
    if (!acct) return 0;
    if (acct.type === 'asset' || acct.type === 'contra_revenue') {
      return debits - credits;
    }
    return credits - debits;
  }

  async summary(from?: Date, to?: Date) {
    const grossProduct = await this.accountBalanceKobo(
      LEDGER_ACCOUNT_CODES.productSales,
      from,
      to,
    );
    const grossShipping = await this.accountBalanceKobo(
      LEDGER_ACCOUNT_CODES.shippingIncome,
      from,
      to,
    );
    const productRefunds = await this.accountBalanceKobo(
      LEDGER_ACCOUNT_CODES.productRefunds,
      from,
      to,
    );
    const shippingRefunds = await this.accountBalanceKobo(
      LEDGER_ACCOUNT_CODES.shippingRefunds,
      from,
      to,
    );

    const withheld = await this.withheldRestockingKobo(from, to);

    const paystackClearing = await this.accountBalanceKobo(
      LEDGER_ACCOUNT_CODES.paystackClearing,
    );
    const bankAndCash = await this.accountBalanceKobo(
      LEDGER_ACCOUNT_CODES.bankAndCash,
    );

    const paidOrderCount = await this.countPaidOrders(from, to);
    const refundCount = await this.countRefunds(from, to);

    return {
      grossProductRevenueKobo: grossProduct,
      grossShippingRevenueKobo: grossShipping,
      productRefundsKobo: productRefunds,
      shippingRefundsKobo: shippingRefunds,
      netProductKobo: grossProduct - productRefunds,
      netShippingKobo: grossShipping - shippingRefunds,
      netTotalKobo:
        grossProduct - productRefunds + grossShipping - shippingRefunds,
      withheldRestockingKobo: withheld,
      cashOutRefundsKobo: productRefunds + shippingRefunds,
      paystackClearingBalanceKobo: paystackClearing,
      bankAndCashBalanceKobo: bankAndCash,
      paidOrderCount,
      refundCount,
    };
  }

  private async countRefunds(from?: Date, to?: Date) {
    const clauses = [];
    if (from) clauses.push(gte(orderRefunds.createdAt, from));
    if (to) clauses.push(lte(orderRefunds.createdAt, to));
    const [row] = await this.db
      .select({ count: sql<number>`count(*)::int` })
      .from(orderRefunds)
      .where(clauses.length ? and(...clauses) : undefined);
    return Number(row?.count ?? 0);
  }

  private async countPaidOrders(from?: Date, to?: Date) {
    const clauses = [eq(orders.status, 'paid')];
    const paidAtOrUpdated = sql`coalesce(${orders.paidAt}, ${orders.updatedAt})`;
    if (from) clauses.push(gte(paidAtOrUpdated, from));
    if (to) clauses.push(lte(paidAtOrUpdated, to));
    const [row] = await this.db
      .select({
        count: sql<number>`count(*)::int`,
      })
      .from(orders)
      .where(and(...clauses));
    return Number(row?.count ?? 0);
  }

  private async withheldRestockingKobo(from?: Date, to?: Date) {
    const clauses = [];
    if (from) clauses.push(gte(orderRefunds.createdAt, from));
    if (to) clauses.push(lte(orderRefunds.createdAt, to));
    const [row] = await this.db
      .select({
        total: sql<number>`coalesce(sum(${orderRefunds.withheldProductKobo}), 0)::int`,
      })
      .from(orderRefunds)
      .where(clauses.length ? and(...clauses) : undefined);
    return Number(row?.total ?? 0);
  }

  async listAccounts() {
    const rows = await this.db
      .select({
        code: ledgerAccounts.code,
        name: ledgerAccounts.name,
        type: ledgerAccounts.type,
      })
      .from(ledgerAccounts)
      .where(eq(ledgerAccounts.isActive, true))
      .orderBy(ledgerAccounts.sortOrder);

    return Promise.all(
      rows.map(async (row) => ({
        ...row,
        balanceKobo: await this.accountBalanceKobo(row.code),
      })),
    );
  }

  async listJournal(input: {
    from?: Date;
    to?: Date;
    limit?: number;
    kind?: 'order_payment' | 'order_refund' | 'paystack_settlement';
    accountCode?: string;
  }) {
    const limit = Math.min(input.limit ?? 50, 200);
    const period = this.periodFilter(input.from, input.to);

    const filters = [];
    if (period) filters.push(period);
    if (input.kind) filters.push(eq(journalEntries.kind, input.kind));

    if (input.accountCode?.trim()) {
      const matching = await this.db
        .selectDistinct({ entryId: journalLines.entryId })
        .from(journalLines)
        .innerJoin(
          ledgerAccounts,
          eq(journalLines.accountId, ledgerAccounts.id),
        )
        .where(eq(ledgerAccounts.code, input.accountCode.trim()));
      const ids = matching.map((m) => m.entryId);
      if (ids.length === 0) return [];
      filters.push(inArray(journalEntries.id, ids));
    }

    const entries =
      filters.length === 0
        ? await this.db
            .select()
            .from(journalEntries)
            .orderBy(desc(journalEntries.postedAt))
            .limit(limit)
        : await this.db
            .select()
            .from(journalEntries)
            .where(filters.length > 1 ? and(...filters) : filters[0])
            .orderBy(desc(journalEntries.postedAt))
            .limit(limit);

    const result = [];
    for (const entry of entries) {
      const lines = await this.db
        .select({
          id: journalLines.id,
          debitKobo: journalLines.debitKobo,
          creditKobo: journalLines.creditKobo,
          accountCode: ledgerAccounts.code,
          accountName: ledgerAccounts.name,
        })
        .from(journalLines)
        .innerJoin(
          ledgerAccounts,
          eq(journalLines.accountId, ledgerAccounts.id),
        )
        .where(eq(journalLines.entryId, entry.id));
      result.push({ ...entry, lines });
    }
    return result;
  }

  async listRefunds(from?: Date, to?: Date) {
    const clauses = [];
    if (from) clauses.push(gte(orderRefunds.createdAt, from));
    if (to) clauses.push(lte(orderRefunds.createdAt, to));

    const rows = await this.db
      .select({
        id: orderRefunds.id,
        orderId: orderRefunds.orderId,
        productRefundKobo: orderRefunds.productRefundKobo,
        shippingRefundKobo: orderRefunds.shippingRefundKobo,
        note: orderRefunds.note,
        createdAt: orderRefunds.createdAt,
        customerName: orders.customerName,
      })
      .from(orderRefunds)
      .innerJoin(orders, eq(orderRefunds.orderId, orders.id))
      .where(clauses.length ? and(...clauses) : undefined)
      .orderBy(desc(orderRefunds.createdAt))
      .limit(200);

    return rows.map((r) => ({
      ...r,
      orderNumber: r.orderId.slice(0, 8).toUpperCase(),
      createdAt: r.createdAt.toISOString(),
    }));
  }

  async listSettlements() {
    return this.listJournal({
      kind: 'paystack_settlement',
      limit: 100,
    });
  }
}