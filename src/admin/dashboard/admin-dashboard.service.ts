import { Inject, Injectable } from '@nestjs/common';
import { and, asc, desc, eq, gte, lte, sql } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../../db/db.module.js';
import { PgEnum, pgEnumEq } from '../../db/pg-enum.js';
import {
  locations,
  orderItems,
  orders,
  products,
  productVariants,
} from '../../db/schema.js';

function startOfUtcDay(date = new Date()): Date {
  return new Date(
    Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate()),
  );
}

function startOfUtcMonth(date = new Date()): Date {
  return new Date(
    Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), 1),
  );
}

@Injectable()
export class AdminDashboardService {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  async snapshot() {
    const dayStart = startOfUtcDay();
    const dayEnd = new Date(dayStart.getTime() + 86_400_000 - 1);
    const monthStart = startOfUtcMonth();

    const paidToday = await this.db
      .select({
        count: sql<number>`count(*)::int`,
        total: sql<number>`coalesce(sum(${orders.totalKobo}), 0)::int`,
      })
      .from(orders)
      .where(
        and(
          pgEnumEq(orders.status, PgEnum.orderStatus, 'paid'),
          gte(orders.updatedAt, dayStart),
          lte(orders.updatedAt, dayEnd),
        ),
      );

    const awaiting = await this.db
      .select({
        count: sql<number>`count(*)::int`,
        total: sql<number>`coalesce(sum(${orders.totalKobo}), 0)::int`,
      })
      .from(orders)
      .where(pgEnumEq(orders.status, PgEnum.orderStatus, 'placed'));

    const lowStock = await this.db
      .select({
        variantId: productVariants.id,
        sku: productVariants.sku,
        label: productVariants.label,
        stock: productVariants.stock,
        productName: products.name,
      })
      .from(productVariants)
      .innerJoin(products, eq(products.id, productVariants.productId))
      .where(lte(productVariants.stock, 2))
      .orderBy(asc(productVariants.stock), asc(products.name))
      .limit(12);

    const recentRows = await this.db
      .select({
        order: orders,
        state: locations.state,
        city: locations.city,
      })
      .from(orders)
      .innerJoin(locations, eq(locations.id, orders.deliveryLocationId))
      .orderBy(desc(orders.createdAt))
      .limit(15);

    const recentOrders = [];
    for (const row of recentRows) {
      const items = await this.db
        .select({
          productName: orderItems.productName,
          variantLabel: orderItems.variantLabel,
          quantity: orderItems.quantity,
        })
        .from(orderItems)
        .where(eq(orderItems.orderId, row.order.id));

      const itemSummary = items
        .map((i) => `${i.productName} (${i.variantLabel}) ×${i.quantity}`)
        .join(', ');

      recentOrders.push({
        id: row.order.id,
        orderNumber: row.order.id.slice(0, 8).toUpperCase(),
        status: row.order.status,
        customerName: row.order.customerName,
        locationLine: [row.city, row.state].filter(Boolean).join(', '),
        itemsSummary: itemSummary,
        totalKobo: row.order.totalKobo,
        createdAt: row.order.createdAt.toISOString(),
      });
    }

    const topRows = await this.db
      .select({
        productName: orderItems.productName,
        units: sql<number>`coalesce(sum(${orderItems.quantity}), 0)::int`,
        revenueKobo:
          sql<number>`coalesce(sum(${orderItems.quantity} * ${orderItems.unitPriceKobo}), 0)::int`,
      })
      .from(orderItems)
      .innerJoin(orders, eq(orders.id, orderItems.orderId))
      .where(
        and(
          pgEnumEq(orders.status, PgEnum.orderStatus, 'paid'),
          gte(orders.createdAt, monthStart),
        ),
      )
      .groupBy(orderItems.productName)
      .orderBy(sql`sum(${orderItems.quantity} * ${orderItems.unitPriceKobo}) desc`)
      .limit(5);

    const today = paidToday[0];
    const pending = awaiting[0];

    return {
      generatedAt: new Date().toISOString(),
      today: {
        netRevenueKobo: Number(today?.total ?? 0),
        paidOrderCount: Number(today?.count ?? 0),
      },
      awaitingPayment: {
        count: Number(pending?.count ?? 0),
        totalKobo: Number(pending?.total ?? 0),
      },
      lowStock: lowStock.map((r) => ({
        variantId: r.variantId,
        sku: r.sku,
        label: r.label,
        stock: r.stock,
        productName: r.productName,
      })),
      recentOrders,
      topProductsMonth: topRows.map((r) => ({
        productName: r.productName,
        unitsSold: Number(r.units),
        revenueKobo: Number(r.revenueKobo),
      })),
    };
  }
}