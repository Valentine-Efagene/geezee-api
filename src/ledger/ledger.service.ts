import {
  BadRequestException,
  Inject,
  Injectable,
  Logger,
} from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import { and, eq, sql } from 'drizzle-orm';
import { DRIZZLE, type DbTransaction, type DrizzleDb } from '../db/db.module.js';
import {
  journalEntries,
  journalLines,
  ledgerAccounts,
  orderRefunds,
  orders,
  type Order,
} from '../db/schema.js';
import { LEDGER_ACCOUNT_CODES } from './ledger-chart.data.js';
import type { PostLineInput } from './ledger.types.js';
import type { ProductDeductionInput } from './refund-math.js';
import { computeProductRefundFromDeduction } from './refund-math.js';

type Executor = DbTransaction | DrizzleDb;

@Injectable()
export class LedgerService {
  private readonly logger = new Logger(LedgerService.name);
  private accountIdByCode = new Map<string, string>();

  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  async warmAccountCache(): Promise<void> {
    const rows = await this.db
      .select({ id: ledgerAccounts.id, code: ledgerAccounts.code })
      .from(ledgerAccounts)
      .where(eq(ledgerAccounts.isActive, true));
    this.accountIdByCode = new Map(rows.map((r) => [r.code, r.id]));
  }

  private accountId(code: string): string {
    const id = this.accountIdByCode.get(code);
    if (!id) {
      throw new BadRequestException(`Unknown ledger account code ${code}`);
    }
    return id;
  }

  async postEntry(
    tx: Executor,
    input: {
      reference: string;
      kind: 'order_payment' | 'order_refund' | 'paystack_settlement';
      description?: string;
      metadata?: Record<string, unknown>;
      lines: PostLineInput[];
    },
  ): Promise<string | 'duplicate'> {
    const [existing] = await tx
      .select({ id: journalEntries.id })
      .from(journalEntries)
      .where(eq(journalEntries.reference, input.reference))
      .limit(1);
    if (existing) {
      return 'duplicate';
    }

    let debitTotal = 0;
    let creditTotal = 0;
    for (const line of input.lines) {
      const debit = line.debitKobo ?? 0;
      const credit = line.creditKobo ?? 0;
      if (debit < 0 || credit < 0 || (debit > 0 && credit > 0)) {
        throw new BadRequestException('Invalid journal line');
      }
      if (debit === 0 && credit === 0) {
        throw new BadRequestException('Journal line must have debit or credit');
      }
      debitTotal += debit;
      creditTotal += credit;
    }
    if (debitTotal !== creditTotal) {
      throw new BadRequestException(
        `Unbalanced journal: debit ${debitTotal} !== credit ${creditTotal}`,
      );
    }

    const entryId = randomUUID();
    await tx.insert(journalEntries).values({
      id: entryId,
      reference: input.reference,
      kind: input.kind,
      description: input.description ?? null,
      metadata: input.metadata ?? null,
    });

    for (const line of input.lines) {
      await tx.insert(journalLines).values({
        id: randomUUID(),
        entryId,
        accountId: this.accountId(line.accountCode),
        debitKobo: line.debitKobo ?? 0,
        creditKobo: line.creditKobo ?? 0,
      });
    }

    return entryId;
  }

  async postOrderPayment(
    tx: Executor,
    order: Pick<
      Order,
      'id' | 'subtotalKobo' | 'deliveryFeeKobo' | 'totalKobo'
    >,
    paystackTransactionId?: string,
  ): Promise<'posted' | 'duplicate'> {
    const reference = `order-payment:${order.id}`;
    const result = await this.postEntry(tx, {
      reference,
      kind: 'order_payment',
      description: `Order payment ${order.id.slice(0, 8)}`,
      metadata: {
        orderId: order.id,
        paystackTransactionId: paystackTransactionId ?? null,
      },
      lines: [
        {
          accountCode: LEDGER_ACCOUNT_CODES.paystackClearing,
          debitKobo: order.totalKobo,
        },
        {
          accountCode: LEDGER_ACCOUNT_CODES.productSales,
          creditKobo: order.subtotalKobo,
        },
        ...(order.deliveryFeeKobo > 0
          ? [
              {
                accountCode: LEDGER_ACCOUNT_CODES.shippingIncome,
                creditKobo: order.deliveryFeeKobo,
              },
            ]
          : []),
      ],
    });
    return result === 'duplicate' ? 'duplicate' : 'posted';
  }

  async postPaystackSettlement(
    tx: Executor,
    input: {
      settlementId: string;
      effectiveAmountKobo: number;
      feesKobo: number;
      processedKobo: number;
    },
  ): Promise<'posted' | 'duplicate'> {
    if (
      input.effectiveAmountKobo < 0 ||
      input.feesKobo < 0 ||
      input.processedKobo <= 0
    ) {
      throw new BadRequestException('Invalid settlement amounts');
    }
    if (input.effectiveAmountKobo + input.feesKobo !== input.processedKobo) {
      throw new BadRequestException('Settlement amounts do not balance');
    }

    const reference = `paystack-settlement:${input.settlementId}`;
    const result = await this.postEntry(tx, {
      reference,
      kind: 'paystack_settlement',
      description: `Paystack settlement ${input.settlementId}`,
      metadata: { paystackSettlementId: input.settlementId },
      lines: [
        {
          accountCode: LEDGER_ACCOUNT_CODES.bankAndCash,
          debitKobo: input.effectiveAmountKobo,
        },
        ...(input.feesKobo > 0
          ? [
              {
                accountCode: LEDGER_ACCOUNT_CODES.paystackFees,
                debitKobo: input.feesKobo,
              },
            ]
          : []),
        {
          accountCode: LEDGER_ACCOUNT_CODES.paystackClearing,
          creditKobo: input.processedKobo,
        },
      ],
    });
    return result === 'duplicate' ? 'duplicate' : 'posted';
  }

  async refundTotalsForOrder(tx: Executor, orderId: string) {
    const [row] = await tx
      .select({
        product: sql<number>`coalesce(sum(${orderRefunds.productRefundKobo}), 0)::int`,
        shipping: sql<number>`coalesce(sum(${orderRefunds.shippingRefundKobo}), 0)::int`,
      })
      .from(orderRefunds)
      .where(eq(orderRefunds.orderId, orderId));
    return {
      productRefundedKobo: Number(row?.product ?? 0),
      shippingRefundedKobo: Number(row?.shipping ?? 0),
    };
  }

  async getRefundContext(orderId: string) {
    const [order] = await this.db
      .select()
      .from(orders)
      .where(eq(orders.id, orderId))
      .limit(1);
    if (!order || order.status !== 'paid') {
      throw new BadRequestException('Order not found or not paid');
    }

    const refunded = await this.refundTotalsForOrder(this.db, orderId);
    return {
      orderId: order.id,
      subtotalKobo: order.subtotalKobo,
      deliveryFeeKobo: order.deliveryFeeKobo,
      totalKobo: order.totalKobo,
      productRefundedKobo: refunded.productRefundedKobo,
      shippingRefundedKobo: refunded.shippingRefundedKobo,
      productRemainingKobo:
        order.subtotalKobo - refunded.productRefundedKobo,
      shippingRemainingKobo:
        order.deliveryFeeKobo - refunded.shippingRefundedKobo,
    };
  }

  async postOrderRefund(
    tx: Executor,
    input: {
      orderId: string;
      productRefundKobo: number;
      shippingRefundKobo: number;
      withheldProductKobo: number;
      deductionKind: 'none' | 'percent' | 'fixed';
      deductionValue: number | null;
      recordedByUserId: string | null;
      note?: string;
    },
  ): Promise<{ refundId: string }> {
    const [order] = await tx
      .select()
      .from(orders)
      .where(
        and(
          eq(orders.id, input.orderId),
          eq(orders.status, 'paid'),
        ),
      )
      .for('update')
      .limit(1);
    if (!order) {
      throw new BadRequestException('Order not found or not paid');
    }

    if (input.productRefundKobo < 0 || input.shippingRefundKobo < 0) {
      throw new BadRequestException('Refund amounts must be non-negative');
    }
    const cashOut = input.productRefundKobo + input.shippingRefundKobo;
    if (cashOut <= 0) {
      throw new BadRequestException('Refund must be greater than zero');
    }

    const refunded = await this.refundTotalsForOrder(tx, order.id);
    const productRemaining =
      order.subtotalKobo - refunded.productRefundedKobo;
    const shippingRemaining =
      order.deliveryFeeKobo - refunded.shippingRefundedKobo;

    if (input.productRefundKobo > productRemaining) {
      throw new BadRequestException('Product refund exceeds remaining product');
    }
    if (input.shippingRefundKobo > shippingRemaining) {
      throw new BadRequestException(
        'Shipping refund exceeds remaining shipping',
      );
    }
    if (
      input.withheldProductKobo + input.productRefundKobo >
      productRemaining
    ) {
      throw new BadRequestException(
        'Product payout plus withheld exceeds remaining product',
      );
    }

    const refundId = randomUUID();
    const reference = `order-refund:${refundId}`;

    const entryId = await this.postEntry(tx, {
      reference,
      kind: 'order_refund',
      description: `Order refund ${order.id.slice(0, 8)}`,
      metadata: { orderId: order.id, refundId },
      lines: [
        ...(input.productRefundKobo > 0
          ? [
              {
                accountCode: LEDGER_ACCOUNT_CODES.productRefunds,
                debitKobo: input.productRefundKobo,
              },
            ]
          : []),
        ...(input.shippingRefundKobo > 0
          ? [
              {
                accountCode: LEDGER_ACCOUNT_CODES.shippingRefunds,
                debitKobo: input.shippingRefundKobo,
              },
            ]
          : []),
        {
          accountCode: LEDGER_ACCOUNT_CODES.bankAndCash,
          creditKobo: cashOut,
        },
      ],
    });

    if (entryId === 'duplicate') {
      throw new BadRequestException('Duplicate refund reference');
    }

    await tx.insert(orderRefunds).values({
      id: refundId,
      orderId: order.id,
      productRefundKobo: input.productRefundKobo,
      shippingRefundKobo: input.shippingRefundKobo,
      withheldProductKobo: input.withheldProductKobo,
      deductionKind: input.deductionKind,
      deductionValue: input.deductionValue,
      journalEntryId: entryId,
      recordedByUserId: input.recordedByUserId,
      note: input.note?.trim() || null,
    });

    return { refundId };
  }

  resolveProductRefundAmounts(
    remainingProductKobo: number,
    explicitProductRefundKobo: number | undefined,
    deduction: ProductDeductionInput,
  ): {
    productRefundKobo: number;
    withheldProductKobo: number;
    deductionKind: 'none' | 'percent' | 'fixed';
    deductionValue: number | null;
  } {
    if (explicitProductRefundKobo !== undefined) {
      if (
        explicitProductRefundKobo < 0 ||
        explicitProductRefundKobo > remainingProductKobo
      ) {
        throw new BadRequestException('Invalid product refund amount');
      }
      return {
        productRefundKobo: explicitProductRefundKobo,
        withheldProductKobo: 0,
        deductionKind: 'none',
        deductionValue: null,
      };
    }

    const computed = computeProductRefundFromDeduction(
      remainingProductKobo,
      deduction,
    );
    return {
      ...computed,
      deductionKind: deduction.kind,
      deductionValue:
        deduction.kind === 'percent'
          ? deduction.percent
          : deduction.kind === 'fixed'
            ? deduction.fixedKobo
            : null,
    };
  }
}