import {
  Inject,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { desc, eq, inArray } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import {
  journalEntries,
  journalLines,
  ledgerAccounts,
  locations,
  orderItems,
  orderRefunds,
  orders,
} from '../db/schema.js';
import { formatLocationDisplayLine } from '../location/location.util.js';
import { LedgerService } from './ledger.service.js';

@Injectable()
export class AdminOrdersService {
  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly ledger: LedgerService,
  ) {}

  async listPaidOrders() {
    const rows = await this.db
      .select()
      .from(orders)
      .where(eq(orders.status, 'paid'))
      .orderBy(desc(orders.paidAt), desc(orders.updatedAt))
      .limit(200);

    const result = [];
    for (const order of rows) {
      const items = await this.db
        .select()
        .from(orderItems)
        .where(eq(orderItems.orderId, order.id));
      const refunded = await this.ledger.refundTotalsForOrder(this.db, order.id);
      const productRemaining = order.subtotalKobo - refunded.productRefundedKobo;
      const shippingRemaining =
        order.deliveryFeeKobo - refunded.shippingRefundedKobo;
      const totalRefunded =
        refunded.productRefundedKobo + refunded.shippingRefundedKobo;
      const totalRemaining = productRemaining + shippingRemaining;

      let status: 'paid' | 'partial_refund' = 'paid';
      if (totalRefunded > 0 && totalRemaining > 0) status = 'partial_refund';
      else if (totalRefunded > 0 && totalRemaining <= 0) status = 'partial_refund';

      const itemsSummary = items
        .map(
          (i) => `${i.productName} — ${i.variantLabel} × ${i.quantity}`,
        )
        .join('; ');

      result.push({
        id: order.id,
        orderNumber: order.id.slice(0, 8).toUpperCase(),
        customerName: order.customerName,
        customerEmail: order.customerEmail,
        customerPhone: order.customerPhone,
        subtotalKobo: order.subtotalKobo,
        deliveryFeeKobo: order.deliveryFeeKobo,
        totalKobo: order.totalKobo,
        paidAt: (order.paidAt ?? order.updatedAt).toISOString(),
        createdAt: order.createdAt.toISOString(),
        itemsSummary,
        productRefundedKobo: refunded.productRefundedKobo,
        shippingRefundedKobo: refunded.shippingRefundedKobo,
        productRemainingKobo: productRemaining,
        shippingRemainingKobo: shippingRemaining,
        totalRemainingKobo: totalRemaining,
        refundStatus: status,
      });
    }
    return result;
  }

  async getOrderDetail(orderId: string) {
    const [order] = await this.db
      .select()
      .from(orders)
      .where(eq(orders.id, orderId))
      .limit(1);
    if (!order) throw new NotFoundException('Order not found');

    const items = await this.db
      .select()
      .from(orderItems)
      .where(eq(orderItems.orderId, order.id));

    const [loc] = await this.db
      .select()
      .from(locations)
      .where(eq(locations.id, order.deliveryLocationId))
      .limit(1);

    const refunds = await this.db
      .select()
      .from(orderRefunds)
      .where(eq(orderRefunds.orderId, order.id))
      .orderBy(desc(orderRefunds.createdAt));

    let refundCaps: {
      productRefundedKobo: number;
      shippingRefundedKobo: number;
      productRemainingKobo: number;
      shippingRemainingKobo: number;
    } | null = null;

    if (order.status === 'paid') {
      try {
        const ctx = await this.ledger.getRefundContext(order.id);
        refundCaps = {
          productRefundedKobo: ctx.productRefundedKobo,
          shippingRefundedKobo: ctx.shippingRefundedKobo,
          productRemainingKobo: ctx.productRemainingKobo,
          shippingRemainingKobo: ctx.shippingRemainingKobo,
        };
      } catch {
        refundCaps = null;
      }
    }

    const journalEntryIds = new Set<string>();
    const paymentRef = `order-payment:${order.id}`;
    const [paymentEntry] = await this.db
      .select({ id: journalEntries.id })
      .from(journalEntries)
      .where(eq(journalEntries.reference, paymentRef))
      .limit(1);
    if (paymentEntry) journalEntryIds.add(paymentEntry.id);
    for (const r of refunds) {
      journalEntryIds.add(r.journalEntryId);
    }

    const journal: Array<{
      id: string;
      reference: string;
      kind: string;
      postedAt: Date;
      description: string | null;
      lines: {
        accountCode: string;
        accountName: string;
        debitKobo: number;
        creditKobo: number;
      }[];
    }> = [];

    if (journalEntryIds.size > 0) {
      const entries = await this.db
        .select()
        .from(journalEntries)
        .where(inArray(journalEntries.id, [...journalEntryIds]))
        .orderBy(desc(journalEntries.postedAt));

      for (const entry of entries) {
        const lines = await this.db
          .select({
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
        journal.push({ ...entry, lines });
      }
    }

    return {
      id: order.id,
      orderNumber: order.id.slice(0, 8).toUpperCase(),
      status: order.status,
      createdAt: order.createdAt,
      paidAt: order.status === 'paid' ? order.updatedAt : null,
      customerName: order.customerName,
      customerEmail: order.customerEmail,
      customerPhone: order.customerPhone,
      delivery: loc
        ? {
            state: loc.state,
            city: loc.city,
            address: loc.address,
            line: formatLocationDisplayLine(loc),
          }
        : null,
      items: items.map((i) => ({
        productName: i.productName,
        variantLabel: i.variantLabel,
        quantity: i.quantity,
        unitPriceKobo: i.unitPriceKobo,
        lineTotalKobo: i.unitPriceKobo * i.quantity,
      })),
      subtotalKobo: order.subtotalKobo,
      deliveryFeeKobo: order.deliveryFeeKobo,
      totalKobo: order.totalKobo,
      paystackReference: order.paystackReference ?? order.id,
      paystackTransactionId: order.paystackTransactionId,
      refunds: refunds.map((r) => ({
        id: r.id,
        productRefundKobo: r.productRefundKobo,
        shippingRefundKobo: r.shippingRefundKobo,
        withheldProductKobo: r.withheldProductKobo,
        note: r.note,
        createdAt: r.createdAt,
      })),
      refundCaps,
      journal,
    };
  }
}