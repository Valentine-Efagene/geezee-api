import {
  Controller,
  HttpCode,
  Inject,
  Logger,
  Post,
  Req,
  UnauthorizedException,
} from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Public } from '@nestjs/authentication';
import { ApiSecurity } from '@nestjs/swagger';
import { SkipThrottle } from '@nestjs/throttler';
import { ConfigService } from '@nestjs/config';
import type { Request } from 'express';
import type { Env } from '../config/env.schema.js';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { paymentWebhookInbox } from '../db/schema.js';
import { LedgerService } from '../ledger/ledger.service.js';
import { OrdersService } from '../orders/orders.service.js';
import {
  settlementAmountsKobo,
  verifyPaystackSignature,
  type PaystackWebhookEvent,
} from './paystack-signature.js';
import { eq } from 'drizzle-orm';

type RawBodyRequest = Request & { rawBody?: Buffer };

function resolvePaystackRawBody(req: RawBodyRequest): Buffer {
  if (req.rawBody && Buffer.isBuffer(req.rawBody)) {
    return req.rawBody;
  }
  if (Buffer.isBuffer(req.body)) {
    return req.body;
  }
  if (req.body && typeof req.body === 'object') {
    return Buffer.from(JSON.stringify(req.body));
  }
  return Buffer.from('');
}

@ApiTags('webhooks')
@Public()
@ApiSecurity({})
@SkipThrottle()
@Controller('webhooks/paystack')
export class PaystackWebhooksController {
  private readonly logger = new Logger(PaystackWebhooksController.name);

  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly config: ConfigService<Env, true>,
    private readonly orders: OrdersService,
    private readonly ledger: LedgerService,
  ) {}

  @Post()
  @HttpCode(200)
  @ApiOperation({ summary: 'Paystack payment webhooks' })
  async receive(@Req() req: RawBodyRequest) {
    const secret = this.config.get('PAYSTACK_SECRET_KEY', { infer: true });
    if (!secret) {
      throw new UnauthorizedException();
    }

    const raw = resolvePaystackRawBody(req);
    const signature = req.headers['x-paystack-signature'];
    if (!verifyPaystackSignature(raw, String(signature ?? ''), secret)) {
      throw new UnauthorizedException();
    }

    let event: PaystackWebhookEvent;
    try {
      event = JSON.parse(raw.toString('utf8')) as PaystackWebhookEvent;
    } catch {
      return { received: true };
    }

    const eventKey = `${event.event}:${event.data?.id ?? 'unknown'}`;

    if (event.event === 'settlement.success' && event.data?.status === 'success') {
      const settlementId = String(event.data.id ?? '');
      const amounts = settlementAmountsKobo(event.data);
      if (!settlementId || !amounts) {
        return { received: true };
      }

      const [seen] = await this.db
        .select({ eventKey: paymentWebhookInbox.eventKey })
        .from(paymentWebhookInbox)
        .where(eq(paymentWebhookInbox.eventKey, eventKey))
        .limit(1);
      if (seen) {
        return { received: true };
      }

      try {
        await this.ledger.warmAccountCache();
        await this.db.transaction(async (tx) => {
          const posted = await this.ledger.postPaystackSettlement(tx, {
            settlementId,
            ...amounts,
          });
          if (posted === 'posted' || posted === 'duplicate') {
            await tx
              .insert(paymentWebhookInbox)
              .values({ eventKey })
              .onConflictDoNothing();
          }
        });
      } catch (err) {
        this.logger.warn('Paystack settlement booking failed', err);
      }

      return { received: true };
    }

    const reference = event.data?.reference;
    if (!reference) {
      return { received: true };
    }

    let emailOrderId: string | null = null;

    await this.db.transaction(async (tx) => {
      if (event.event === 'charge.success' && event.data.status === 'success') {
        const amount = Number(event.data.amount);
        if (!Number.isFinite(amount)) return;
        const outcome = await this.orders.markPaidFromWebhook(
          tx,
          eventKey,
          reference,
          amount,
          String(event.data.id),
        );
        if (outcome === 'paid') {
          emailOrderId = reference;
        }
      } else if (event.event === 'charge.failed') {
        await this.orders.cancelUnpaidFromWebhook(tx, eventKey, reference);
      }
    });

    if (emailOrderId) {
      await this.orders.sendOrderConfirmation(emailOrderId).catch((err) => {
        this.logger.warn('Order confirmation email failed', err);
      });
    }

    return { received: true };
  }
}