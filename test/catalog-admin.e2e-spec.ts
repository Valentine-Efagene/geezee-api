import { Test, type TestingModule } from '@nestjs/testing';
import { INestApplication } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import request from 'supertest';
import { randomUUID } from 'node:crypto';
import { AppModule } from '../src/app.module.js';
import { configureNestApp } from '../src/configure-app.js';
import type { Env } from '../src/config/env.schema.js';
import { DRIZZLE, type DrizzleDb } from '../src/db/db.module.js';
import * as schema from '../src/db/schema.js';
import { createPgliteDb } from './pglite-db.js';

describe('Admin catalog (e2e)', () => {
  let app: INestApplication;
  let db: DrizzleDb;
  let closeDb: () => Promise<void>;
  const adminEmail = `admin-${randomUUID()}@example.com`;
  const userEmail = `user-${randomUUID()}@example.com`;
  const password = 'secure-pass-12';

  beforeAll(async () => {
    process.env.ADMIN_EMAILS = adminEmail;

    const pglite = await createPgliteDb();
    db = pglite.db;
    closeDb = pglite.close;

    const collectionId = randomUUID();
    await db.insert(schema.collections).values({
      id: collectionId,
      slug: 'all-wigs',
      name: 'All wigs',
      sortOrder: 0,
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

  async function tokenFor(email: string): Promise<string> {
    await request(app.getHttpServer())
      .post('/auth/sign-up')
      .send({ email, password });
    const res = await request(app.getHttpServer())
      .post('/auth/token')
      .send({ email, password })
      .expect(200);
    return res.body.accessToken as string;
  }

  it('denies non-admin list', async () => {
    const token = await tokenFor(userEmail);
    await request(app.getHttpServer())
      .get('/admin/products')
      .set('Authorization', `Bearer ${token}`)
      .expect(403);
  });

  it('admin CRUD product', async () => {
    const token = await tokenFor(adminEmail);

    const created = await request(app.getHttpServer())
      .post('/admin/products')
      .set('Authorization', `Bearer ${token}`)
      .send({
        slug: 'e2e-test-unit',
        name: 'E2E Test Unit',
        texture: 'wavy',
        colour: 'Black',
        laceType: '13x6',
        isPublished: true,
        collectionSlugs: ['all-wigs'],
        variants: [
          {
            sku: 'e2e-1',
            label: 'Standard',
            priceKobo: 100_00,
            stock: 2,
            isDefault: true,
          },
        ],
      })
      .expect((res) => expect([200, 201]).toContain(res.status));

    const id = created.body.id as string;
    expect(created.body.slug).toBe('e2e-test-unit');

    await request(app.getHttpServer())
      .get(`/admin/products/${id}`)
      .set('Authorization', `Bearer ${token}`)
      .expect(200);

    await request(app.getHttpServer())
      .patch(`/admin/products/${id}`)
      .set('Authorization', `Bearer ${token}`)
      .send({ name: 'E2E Updated' })
      .expect(200);

    await request(app.getHttpServer())
      .delete(`/admin/products/${id}`)
      .set('Authorization', `Bearer ${token}`)
      .expect((res) => {
        expect(res.status).toBeGreaterThanOrEqual(200);
        expect(res.status).toBeLessThan(300);
      });
  });

  it('denies upload-url for non-admin', async () => {
    const token = await tokenFor(`user2-${randomUUID()}@example.com`);
    await request(app.getHttpServer())
      .post('/admin/media/upload-url')
      .set('Authorization', `Bearer ${token}`)
      .send({ filename: 'x.jpg', contentType: 'image/jpeg' })
      .expect(403);
  });

  it('upload-url requires media env', async () => {
    const uploadAdmin = `admin-upload-${randomUUID()}@example.com`;
    process.env.ADMIN_EMAILS = `${adminEmail},${uploadAdmin}`;
    const token = await tokenFor(uploadAdmin);
    await request(app.getHttpServer())
      .post('/admin/media/upload-url')
      .set('Authorization', `Bearer ${token}`)
      .send({ filename: 'hero.jpg', contentType: 'image/jpeg' })
      .expect(503);
  });
});