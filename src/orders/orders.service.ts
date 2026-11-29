import {
  BadRequestException,
  ConflictException,
  Inject,
  Injectable,
  Logger,
  NotFoundException,
} from '@nestjs/common';
import { randomBytes, randomUUID } from 'node:crypto';
import { and, desc, eq, inArray, sql } from 'drizzle-orm';
import { DRIZZLE, type DbTransaction, type DrizzleDb } from '../db/db.module.js';
import {
  locations,
  orderItems,
  orders,
  paymentWebhookInbox,
  products,
  productVariants,
} from '../db/schema.js';
import { buildDeliveryLocationInput } from '../location/delivery-location.util.js';
import { formatLocationDisplayLine } from '../location/location.util.js';
import { LocationService } from '../location/location.service.js';
import { GeoPlacesService } from '../geo/geo-places.service.js';
import { ShopSettingsService } from '../settings/shop-settings.service.js';
import { LedgerService } from '../ledger/ledger.service.js';
import { TransactionalEmailService } from '../notifications/transactional-email.service.js';
import { PaystackClient } from '../payments/paystack.client.js';
import { generatePaystackReference } from '../payments/paystack-reference.js';
import { formatNgnFromKobo } from './format-order.js';
import type { CheckoutDto } from './orders.schemas.js';
import { normalizePhone, phonesMatch } from './phone.util.js';
import type { SessionUser } from '../auth/session-user.js';

@Injectable()
export class OrdersService {
  private readonly logger = new Logger(OrdersService.name);

  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly geoPlaces: GeoPlacesService,
    private readonly locations: LocationService,
    private readonly shopSettings: ShopSettingsService,
    private readonly emails: TransactionalEmailService,
    private readonly ledger: LedgerService,
    private readonly paystack: PaystackClient,
  ) {}

  private async recordWebhookInbox(
    tx: DbTransaction,
    eventKey: string,
  ): Promise<boolean> {
    const [inbox] = await tx
      .insert(paymentWebhookInbox)
      .values({ eventKey })
      .onConflictDoNothing()
      .returning();
    return Boolean(inbox);
  }

  async checkout(dto: CheckoutDto, user: SessionUser | null) {
    if (!dto.delivery.city?.trim()) {
      throw new BadRequestException('Select a delivery city or area');
    }
    if (!dto.delivery.address?.trim()) {
      throw new BadRequestException('Enter a street address');
    }

    const variantIds = dto.lines.map((l) => l.variantId);
    const idempotencyKey = dto.idempotencyKey?.trim() || null;
    if (idempotencyKey) {
      const [existing] = await this.db
        .select()
        .from(orders)
        .where(eq(orders.checkoutIdempotencyKey, idempotencyKey))
        .limit(1);
      if (existing) {
        return {
          orderId: existing.id,
          paymentAccessToken: existing.paymentAccessToken,
          paystackReference: existing.paystackReference ?? '',
          subtotalKobo: existing.subtotalKobo,
          deliveryFeeKobo: existing.deliveryFeeKobo,
          totalKobo: existing.totalKobo,
        };
      }
    }

    const variants = await this.db
      .select({
        variant: productVariants,
        productName: products.name,
        productStatus: products.status,
      })
      .from(productVariants)
      .innerJoin(products, eq(products.id, productVariants.productId))
      .where(inArray(productVariants.id, variantIds));

    if (variants.length !== variantIds.length) {
      throw new BadRequestException('One or more variants are invalid');
    }

    const variantById = new Map(
      variants.map((row) => [row.variant.id, row] as const),
    );
    let subtotalKobo = 0;
    for (const line of dto.lines) {
      const row = variantById.get(line.variantId)!;
      if (row.productStatus !== 'published') {
        throw new BadRequestException(
          `${row.productName} is not available for purchase`,
        );
      }
      if (row.variant.stock < line.quantity) {
        throw new ConflictException(`Insufficient stock for ${row.variant.label}`);
      }
      subtotalKobo += row.variant.priceKobo * line.quantity;
    }

    const deliveryFeeKobo = await this.shopSettings.getDefaultDeliveryFeeKobo();
    const totalKobo = subtotalKobo + deliveryFeeKobo;

    const locationInput = await buildDeliveryLocationInput(
      this.geoPlaces,
      dto.delivery,
    );

    const deliveryLocationId = await this.locations.create(locationInput);
    if (!deliveryLocationId) {
      throw new BadRequestException('Invalid delivery location');
    }

    const orderId = randomUUID();
    const paymentAccessToken = randomBytes(32).toString('hex');
    const paystackReference = generatePaystackReference();

    await this.db.transaction(async (tx) => {
      await tx.insert(orders).values({
        id: orderId,
        userId: user?.id ?? null,
        status: 'placed',
        paystackReference,
        customerName: dto.customerName.trim(),
        customerPhone: normalizePhone(dto.customerPhone),
        customerEmail: dto.customerEmail.trim().toLowerCase(),
        deliveryLocationId,
        subtotalKobo,
        deliveryFeeKobo,
        totalKobo,
        paymentAccessToken,
        checkoutIdempotencyKey: idempotencyKey,
      });

      for (const line of dto.lines) {
        const row = variantById.get(line.variantId)!;
        const variant = row.variant;

        await tx.insert(orderItems).values({
          id: randomUUID(),
          orderId,
          variantId: variant.id,
          productName: row.productName,
          variantLabel: variant.label,
          unitPriceKobo: variant.priceKobo,
          quantity: line.quantity,
        });

        const [updated] = await tx
          .update(productVariants)
          .set({
            stock: sql`${productVariants.stock} - ${line.quantity}`,
            updatedAt: new Date(),
          })
          .where(
            and(
              eq(productVariants.id, variant.id),
              sql`${productVariants.stock} >= ${line.quantity}`,
            ),
          )
          .returning();
        if (!updated) {
          throw new ConflictException(`Insufficient stock for ${variant.label}`);
        }
      }
    });

    return {
      orderId,
      paymentAccessToken,
      paystackReference,
      subtotalKobo,
      deliveryFeeKobo,
      totalKobo,
    };
  }

  private async findOrderByPaymentReference(
    executor: DrizzleDb | DbTransaction,
    reference: string,
  ) {
    const [byPaystackRef] = await executor
      .select()
      .from(orders)
      .where(eq(orders.paystackReference, reference))
      .limit(1);
    if (byPaystackRef) return byPaystackRef;

    const [byId] = await executor
      .select()
      .from(orders)
      .where(eq(orders.id, reference))
      .limit(1);
    return byId ?? null;
  }

  paymentReferenceFor(order: typeof orders.$inferSelect): string {
    return order.paystackReference?.trim() || order.id;
  }

  async orderIdForPaymentReference(reference: string): Promise<string | null> {
    const order = await this.findOrderByPaymentReference(this.db, reference);
    return order?.id ?? null;
  }

  async startPayment(orderId: string, paymentAccessToken: string) {
    const [order] = await this.db
      .select()
      .from(orders)
      .where(eq(orders.id, orderId))
      .limit(1);
    if (!order) throw new NotFoundException('Order not found');
    if (order.paymentAccessToken !== paymentAccessToken) {
      throw new NotFoundException('Order not found');
    }
    if (order.status !== 'placed') {
      throw new ConflictException(`Order is ${order.status}`);
    }
    return order;
  }

  async findByReference(reference: string, phone: string) {
    const order = await this.findOrderByPaymentReference(this.db, reference);
    if (!order || !phonesMatch(order.customerPhone, phone)) {
      throw new NotFoundException('Order not found');
    }
    if (order.status === 'placed') {
      await this.reconcilePaymentWithPaystack(order.id);
    }
    const [fresh] = await this.db
      .select()
      .from(orders)
      .where(eq(orders.id, order.id))
      .limit(1);
    return this.toPublicOrder(fresh ?? order);
  }

  async reconcilePaymentWithPaystack(
    orderId: string,
  ): Promise<'paid' | 'unchanged'> {
    const [order] = await this.db
      .select()
      .from(orders)
      .where(eq(orders.id, orderId))
      .limit(1);
    if (!order) return 'unchanged';

    const verified = await this.paystack.verifyTransaction(
      this.paymentReferenceFor(order),
    );
    if (!verified || verified.status !== 'success') {
      return 'unchanged';
    }

    const outcome = await this.db.transaction((tx) =>
      this.markPaidFromWebhook(
        tx,
        `verify:${verified.id}`,
        orderId,
        verified.amountKobo,
        String(verified.id),
      ),
    );

    if (outcome === 'paid') {
      await this.sendOrderConfirmation(orderId).catch((err) => {
        this.logger.warn('Order confirmation email failed', err);
      });
      return 'paid';
    }
    return 'unchanged';
  }

  async findMine(userId: string) {
    let rows = await this.db
      .select()
      .from(orders)
      .where(eq(orders.userId, userId))
      .orderBy(desc(orders.createdAt));

    const placed = rows.filter((o) => o.status === 'placed');
    if (placed.length) {
      await Promise.all(
        placed.map((o) => this.reconcilePaymentWithPaystack(o.id)),
      );
      rows = await this.db
        .select()
        .from(orders)
        .where(eq(orders.userId, userId))
        .orderBy(desc(orders.createdAt));
    }

    return Promise.all(rows.map((o) => this.toPublicOrder(o)));
  }

  async markPaidFromWebhook(
    tx: DbTransaction,
    eventKey: string,
    reference: string,
    amountKobo: number,
    paystackTransactionId: string,
  ): Promise<'paid' | 'duplicate' | 'noop'> {
    const existing = await this.findOrderByPaymentReference(tx, reference);

    if (!existing) {
      this.logger.warn(
        `Paystack payment ${paystackTransactionId} references unknown order ${reference}`,
      );
      return 'noop';
    }

    if (existing.status === 'paid') {
      if (existing.paystackTransactionId === paystackTransactionId) {
        await this.recordWebhookInbox(tx, eventKey);
        return 'duplicate';
      }
      this.logger.warn(
        `Paystack payment ${paystackTransactionId} for already-paid order ${reference}`,
      );
      return 'noop';
    }

    if (existing.status !== 'placed') {
      this.logger.warn(
        `Paystack payment ${paystackTransactionId} for order ${reference} in status ${existing.status}`,
      );
      return 'noop';
    }

    if (existing.totalKobo !== amountKobo) {
      this.logger.warn(
        `Paystack amount ${amountKobo} does not match order ${reference} total ${existing.totalKobo}`,
      );
      return 'noop';
    }

    const [order] = await tx
      .update(orders)
      .set({
        status: 'paid',
        paystackTransactionId,
        paidAt: new Date(),
        updatedAt: new Date(),
      })
      .where(
        and(eq(orders.id, existing.id), eq(orders.status, 'placed')),
      )
      .returning();

    if (!order) {
      return 'noop';
    }

    await this.ledger.postOrderPayment(tx, order, paystackTransactionId);
    await this.recordWebhookInbox(tx, eventKey);

    return 'paid';
  }

  async cancelUnpaidFromWebhook(
    tx: DbTransaction,
    eventKey: string,
    reference: string,
  ) {
    const resolved = await this.findOrderByPaymentReference(tx, reference);
    const orderId = resolved?.id ?? reference;

    const [placed] = await tx
      .select({ id: orders.id })
      .from(orders)
      .where(and(eq(orders.id, orderId), eq(orders.status, 'placed')))
      .limit(1);

    if (!placed) {
      const [existing] = await tx
        .select({ status: orders.status })
        .from(orders)
        .where(eq(orders.id, orderId))
        .limit(1);
      if (existing?.status === 'cancelled') {
        await this.recordWebhookInbox(tx, eventKey);
      }
      return;
    }

    const [order] = await tx
      .update(orders)
      .set({
        status: 'cancelled',
        updatedAt: new Date(),
      })
      .where(
        and(
          eq(orders.id, orderId),
          eq(orders.status, 'placed'),
        ),
      )
      .returning();
    if (!order) return;

    await this.recordWebhookInbox(tx, eventKey);

    const items = await tx
      .select()
      .from(orderItems)
      .where(eq(orderItems.orderId, order.id));
    for (const item of items) {
      await tx
        .update(productVariants)
        .set({
          stock: sql`${productVariants.stock} + ${item.quantity}`,
          updatedAt: new Date(),
        })
        .where(eq(productVariants.id, item.variantId));
    }
  }

  async sendOrderConfirmation(orderId: string) {
    const [order] = await this.db
      .select()
      .from(orders)
      .where(eq(orders.id, orderId))
      .limit(1);
    if (!order) return;

    const location = await this.locations.findById(order.deliveryLocationId);
    const deliveryAddress = formatLocationDisplayLine(location);
    const orderNumber = order.id.slice(0, 8).toUpperCase();
    const orderDate = order.createdAt.toISOString().slice(0, 10);

    await this.emails.sendOrderConfirmation(order.customerEmail, {
      greeting: `Hi ${order.customerName.split(' ')[0] || 'there'},`,
      orderNumber,
      orderDate,
      totalFormatted: formatNgnFromKobo(order.totalKobo),
      deliveryAddress,
      orderItemsHtml: '',
    });
  }

  private async toPublicOrder(order: typeof orders.$inferSelect) {
    const items = await this.db
      .select()
      .from(orderItems)
      .where(eq(orderItems.orderId, order.id));
    const [loc] = await this.db
      .select()
      .from(locations)
      .where(eq(locations.id, order.deliveryLocationId))
      .limit(1);

    return {
      id: order.id,
      orderNumber: order.id.slice(0, 8).toUpperCase(),
      status: order.status,
      customerName: order.customerName,
      customerEmail: order.customerEmail,
      subtotalKobo: order.subtotalKobo,
      deliveryFeeKobo: order.deliveryFeeKobo,
      totalKobo: order.totalKobo,
      createdAt: order.createdAt,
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
      })),
    };
  }
}