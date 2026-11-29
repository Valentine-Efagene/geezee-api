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
  orderRefunds,
  productVariants,
  products,
} from '../src/db/schema.js';
import { createPgliteDb } from './pglite-db.js';

describe('Finance ledger (e2e)', () => {
  let app: INestApplication;
  let closeDb: () => Promise<void>;
  let db: DrizzleDb;
  const secret = process.env.PAYSTACK_SECRET_KEY!;
  const adminEmail = `admin-${randomUUID()}@example.com`;
  const password = 'secure-pass-12';
  let variantId: string;

  beforeAll(async () => {
    process.env.ADMIN_EMAILS = adminEmail;
    const pglite = await createPgliteDb();
    db = pglite.db;
    closeDb = pglite.close;

    const productId = randomUUID();
    variantId = randomUUID();
    await db.insert(products).values({
      id: productId,
      slug: `fin-${productId.slice(0, 8)}`,
      name: 'Finance Test Wig',
      texture: 'curly',
      colour: 'black',
      laceType: '13x4',
    });
    await db.insert(productVariants).values({
      id: variantId,
      productId,
      sku: `SKU-${variantId.slice(0, 6)}`,
      label: 'Default',
      priceKobo: 100_000,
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
    delete process.env.ADMIN_EMAILS;
    await app?.close();
    await closeDb?.();
  });

  async function adminToken(): Promise<string> {
    await request(app.getHttpServer())
      .post('/auth/sign-up')
      .send({ email: adminEmail, password });
    const res = await request(app.getHttpServer())
      .post('/auth/token')
      .send({ email: adminEmail, password })
      .expect(200);
    return res.body.accessToken as string;
  }

  it('records refund with 10% product withhold', async () => {
    const checkoutRes = await request(app.getHttpServer())
      .post('/checkout')
      .send({
        customerName: 'Buyer',
        customerPhone: '08031234567',
        customerEmail: 'buyer2@example.com',
        delivery: {
          country: 'Nigeria',
          state: 'Lagos',
          city: 'Ikeja',
          address: '1 Test St',
        },
        lines: [{ variantId, quantity: 1 }],
      })
      .expect((res) => {
        if (res.status !== 200 && res.status !== 201) {
          throw new Error(`${res.status} ${res.text}`);
        }
      });

    const { orderId, totalKobo, subtotalKobo } = checkoutRes.body as {
      orderId: string;
      totalKobo: number;
      subtotalKobo: number;
    };

    const event = {
      event: 'charge.success',
      data: {
        id: 999002,
        reference: orderId,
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

    const token = await adminToken();

    const refundRes = await request(app.getHttpServer())
      .post('/admin/finance/refunds')
      .set('Authorization', `Bearer ${token}`)
      .send({
        orderId,
        productDeductionPercent: 10,
        shippingRefundKobo: 0,
      })
      .expect(201);

    expect(refundRes.body.refundId).toBeDefined();

    const [refund] = await db
      .select()
      .from(orderRefunds)
      .where(eq(orderRefunds.orderId, orderId));
    expect(refund.productRefundKobo).toBe(Math.floor(subtotalKobo * 0.9));
    expect(refund.withheldProductKobo).toBe(subtotalKobo - refund.productRefundKobo);

    await request(app.getHttpServer())
      .post('/admin/finance/refunds')
      .set('Authorization', `Bearer ${token}`)
      .send({
        orderId,
        productRefundKobo: subtotalKobo,
        shippingRefundKobo: 0,
      })
      .expect(400);
  });

  it('books Paystack settlement.success', async () => {
    const event = {
      event: 'settlement.success',
      data: {
        id: 7001,
        status: 'success',
        effective_amount: 95_000,
        total_fees: 5_000,
        total_processed: 100_000,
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

    const [entry] = await db
      .select()
      .from(journalEntries)
      .where(eq(journalEntries.reference, 'paystack-settlement:7001'))
      .limit(1);
    expect(entry).toBeDefined();
    expect(entry!.kind).toBe('paystack_settlement');
  });
});