import { Test, type TestingModule } from '@nestjs/testing';
import { INestApplication } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { createHmac, randomUUID } from 'node:crypto';
import request from 'supertest';
import { eq } from 'drizzle-orm';
import { AppModule } from '../src/app.module.js';
import { configureNestApp } from '../src/configure-app.js';
import type { Env } from '../src/config/env.schema.js';
import { DRIZZLE, type DrizzleDb } from '../src/db/db.module.js';
import {
  journalEntries,
  journalLines,
  ledgerAccounts,
  paymentWebhookInbox,
  productVariants,
  products,
} from '../src/db/schema.js';
import { createPgliteDb } from './pglite-db.js';

describe('Paystack checkout (e2e)', () => {
  let app: INestApplication;
  let closeDb: () => Promise<void>;
  let db: DrizzleDb;
  const secret = process.env.PAYSTACK_SECRET_KEY!;

  let variantId: string;

  beforeAll(async () => {
    const pglite = await createPgliteDb();
    db = pglite.db;
    closeDb = pglite.close;

    const productId = randomUUID();
    variantId = randomUUID();
    await db.insert(products).values({
      id: productId,
      slug: `test-${productId.slice(0, 8)}`,
      name: 'Test Wig',
      texture: 'curly',
      colour: 'black',
      laceType: '13x4',
    });
    await db.insert(productVariants).values({
      id: variantId,
      productId,
      sku: `SKU-${variantId.slice(0, 6)}`,
      label: 'Default',
      priceKobo: 500_000,
      stock: 5,
    });

    const moduleFixture: TestingModule = await Test.createTestingModule({
      imports: [AppModule],
    })
      .overrideProvider(DRIZZLE)
      .useValue(db)
      .compile();

    app = moduleFixture.createNestApplication();
    const config = app.get(ConfigService<Env, true>);
    configureNestApp(app, config);
    await app.init();
  });

  afterAll(async () => {
    await app?.close();
    await closeDb?.();
  });

  it('checkout, webhook marks paid, lookup by phone', async () => {
    const checkoutRes = await request(app.getHttpServer())
      .post('/checkout')
      .send({
        customerName: 'Test Buyer',
        customerPhone: '08031234567',
        customerEmail: 'buyer@example.com',
        delivery: {
          country: 'Nigeria',
          state: 'Lagos',
          city: 'Ikeja',
          address: '12 Admiralty Way',
        },
        lines: [{ variantId, quantity: 1 }],
      })
      .expect((res) => {
        if (res.status !== 200 && res.status !== 201) {
          throw new Error(`checkout failed: ${res.status} ${res.text}`);
        }
      });

    const { orderId, paystackReference, paymentAccessToken, totalKobo } =
      checkoutRes.body as {
        orderId: string;
        paystackReference: string;
        paymentAccessToken: string;
        totalKobo: number;
      };

    expect(paystackReference).toMatch(/^GZ-/);

    const event = {
      event: 'charge.success',
      data: {
        id: 999001,
        reference: paystackReference,
        amount: totalKobo,
        status: 'success',
      },
    };
    const body = JSON.stringify(event);
    const hash = createHmac('sha512', secret).update(body).digest('hex');

    await request(app.getHttpServer())
      .post('/webhooks/paystack')
      .set('Content-Type', 'application/json')
      .set('x-paystack-signature', hash)
      .send(event)
      .expect(200);

    const lookup = await request(app.getHttpServer())
      .get(`/orders/by-reference/${encodeURIComponent(paystackReference)}`)
      .query({ phone: '08031234567' })
      .expect(200);

    expect(lookup.body.status).toBe('paid');

    await request(app.getHttpServer())
      .get(`/orders/by-reference/${orderId}`)
      .query({ phone: '08031234567' })
      .expect(200);

    const [entry] = await db
      .select()
      .from(journalEntries)
      .where(eq(journalEntries.reference, `order-payment:${orderId}`))
      .limit(1);
    expect(entry).toBeDefined();

    const lines = await db
      .select({
        code: ledgerAccounts.code,
        debitKobo: journalLines.debitKobo,
        creditKobo: journalLines.creditKobo,
      })
      .from(journalLines)
      .innerJoin(
        ledgerAccounts,
        eq(journalLines.accountId, ledgerAccounts.id),
      )
      .where(eq(journalLines.entryId, entry!.id));

    const byCode = Object.fromEntries(lines.map((l) => [l.code, l]));
    expect(byCode['1100']?.debitKobo).toBe(totalKobo);
    expect(byCode['4000']?.creditKobo).toBe(checkoutRes.body.subtotalKobo);
    const deliveryFee = checkoutRes.body.deliveryFeeKobo ?? 0;
    if (deliveryFee > 0) {
      expect(byCode['4100']?.creditKobo).toBe(deliveryFee);
    } else {
      expect(byCode['4100']).toBeUndefined();
    }

    const [variant] = await db
      .select()
      .from(productVariants)
      .where(eq(productVariants.id, variantId));
    expect(variant.stock).toBe(4);

    // idempotent webhook replay
    await request(app.getHttpServer())
      .post('/webhooks/paystack')
      .set('Content-Type', 'application/json')
      .set('x-paystack-signature', hash)
      .send(event)
      .expect(200);
  });

  it('retries charge.success after a noop amount mismatch', async () => {
    const checkoutRes = await request(app.getHttpServer())
      .post('/checkout')
      .send({
        customerName: 'Mismatch Buyer',
        customerPhone: '08031234568',
        customerEmail: 'mismatch@example.com',
        delivery: {
          country: 'Nigeria',
          state: 'Lagos',
          city: 'Ikeja',
          address: '2 Test St',
        },
        lines: [{ variantId, quantity: 1 }],
      })
      .expect((res) => {
        if (res.status !== 200 && res.status !== 201) {
          throw new Error(`checkout failed: ${res.status} ${res.text}`);
        }
      });

    const { orderId, paystackReference, totalKobo } = checkoutRes.body as {
      orderId: string;
      paystackReference: string;
      totalKobo: number;
    };

    const badEvent = {
      event: 'charge.success',
      data: {
        id: 999010,
        reference: paystackReference,
        amount: totalKobo - 1,
        status: 'success',
      },
    };
    const badBody = JSON.stringify(badEvent);
    const badHash = createHmac('sha512', secret)
      .update(badBody)
      .digest('hex');

    await request(app.getHttpServer())
      .post('/webhooks/paystack')
      .set('Content-Type', 'application/json')
      .set('x-paystack-signature', badHash)
      .send(badEvent)
      .expect(200);

    const inboxAfterBad = await db.select().from(paymentWebhookInbox);
    expect(inboxAfterBad).toHaveLength(0);

    const goodEvent = {
      event: 'charge.success',
      data: {
        id: 999010,
        reference: paystackReference,
        amount: totalKobo,
        status: 'success',
      },
    };
    const goodBody = JSON.stringify(goodEvent);
    const goodHash = createHmac('sha512', secret)
      .update(goodBody)
      .digest('hex');

    await request(app.getHttpServer())
      .post('/webhooks/paystack')
      .set('Content-Type', 'application/json')
      .set('x-paystack-signature', goodHash)
      .send(goodEvent)
      .expect(200);

    const lookup = await request(app.getHttpServer())
      .get(`/orders/by-reference/${orderId}`)
      .query({ phone: '08031234568' })
      .expect(200);

    expect(lookup.body.status).toBe('paid');
  });
});