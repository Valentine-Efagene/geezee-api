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
import { PgEnum, pgEnumCast, pgEnumEq } from '../db/pg-enum.js';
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
  ) {}

  async checkout(dto: CheckoutDto, user: SessionUser | null) {
    const variantIds = dto.lines.map((l) => l.variantId);
    const variants = await this.db
      .select({
        variant: productVariants,
        productName: products.name,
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

    await this.db.transaction(async (tx) => {
      await tx.insert(orders).values({
        id: orderId,
        userId: user?.id ?? null,
        status: pgEnumCast(PgEnum.orderStatus, 'placed'),
        customerName: dto.customerName.trim(),
        customerPhone: normalizePhone(dto.customerPhone),
        customerEmail: dto.customerEmail.trim().toLowerCase(),
        deliveryLocationId,
        subtotalKobo,
        deliveryFeeKobo,
        totalKobo,
        paymentAccessToken,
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
      subtotalKobo,
      deliveryFeeKobo,
      totalKobo,
    };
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
    const [order] = await this.db
      .select()
      .from(orders)
      .where(eq(orders.id, reference))
      .limit(1);
    if (!order || !phonesMatch(order.customerPhone, phone)) {
      throw new NotFoundException('Order not found');
    }
    return this.toPublicOrder(order);
  }

  async findMine(userId: string) {
    const rows = await this.db
      .select()
      .from(orders)
      .where(eq(orders.userId, userId))
      .orderBy(desc(orders.createdAt));
    return Promise.all(rows.map((o) => this.toPublicOrder(o)));
  }

  async markPaidFromWebhook(
    tx: DbTransaction,
    eventKey: string,
    reference: string,
    amountKobo: number,
    paystackTransactionId: string,
  ): Promise<'paid' | 'duplicate' | 'noop'> {
    const [inbox] = await tx
      .insert(paymentWebhookInbox)
      .values({ eventKey })
      .onConflictDoNothing()
      .returning();
    if (!inbox) {
      return 'duplicate';
    }

    const [order] = await tx
      .update(orders)
      .set({
        status: pgEnumCast(PgEnum.orderStatus, 'paid'),
        paystackTransactionId,
        updatedAt: new Date(),
      })
      .where(
        and(
          eq(orders.id, reference),
          pgEnumEq(orders.status, PgEnum.orderStatus, 'placed'),
          eq(orders.totalKobo, amountKobo),
        ),
      )
      .returning();

    if (!order) {
      this.logger.warn(
        `Paystack payment ${paystackTransactionId} for order ${reference} changed nothing`,
      );
      return 'noop';
    }

    await this.ledger.postOrderPayment(tx, order, paystackTransactionId);

    return 'paid';
  }

  async cancelUnpaidFromWebhook(
    tx: DbTransaction,
    eventKey: string,
    reference: string,
  ) {
    const [inbox] = await tx
      .insert(paymentWebhookInbox)
      .values({ eventKey })
      .onConflictDoNothing()
      .returning();
    if (!inbox) return;

    const [order] = await tx
      .update(orders)
      .set({
        status: pgEnumCast(PgEnum.orderStatus, 'cancelled'),
        updatedAt: new Date(),
      })
      .where(
        and(
          eq(orders.id, reference),
          pgEnumEq(orders.status, PgEnum.orderStatus, 'placed'),
        ),
      )
      .returning();
    if (!order) return;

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