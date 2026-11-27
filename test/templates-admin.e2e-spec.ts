import { Test, type TestingModule } from '@nestjs/testing';
import { INestApplication } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import request from 'supertest';
import { randomUUID } from 'node:crypto';
import { AppModule } from '../src/app.module.js';
import { configureNestApp } from '../src/configure-app.js';
import type { Env } from '../src/config/env.schema.js';
import { DRIZZLE, type DrizzleDb } from '../src/db/db.module.js';
import { AdminTemplatesService } from '../src/admin/templates/admin-templates.service.js';
import { createPgliteDb } from './pglite-db.js';

describe('Admin templates (e2e)', () => {
  let app: INestApplication;
  let db: DrizzleDb;
  let closeDb: () => Promise<void>;
  const adminEmail = `admin-${randomUUID()}@example.com`;
  const password = 'secure-pass-12';

  beforeAll(async () => {
    process.env.ADMIN_EMAILS = adminEmail;
    const pglite = await createPgliteDb();
    db = pglite.db;
    closeDb = pglite.close;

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

    await app.get(AdminTemplatesService).seedDefaults();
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

  it('lists and previews email templates', async () => {
    const token = await adminToken();
    const list = await request(app.getHttpServer())
      .get('/admin/email-templates')
      .set('Authorization', `Bearer ${token}`)
      .expect(200);
    expect(list.body.length).toBeGreaterThan(0);

    const preview = await request(app.getHttpServer())
      .post('/admin/email-templates/email_verification/preview')
      .set('Authorization', `Bearer ${token}`)
      .send({ variables: { code: '999888' } })
      .expect(201);
    expect(preview.body.subject).toContain('Geezee');
    expect(preview.body.html).toContain('999888');
  });

  it('patches document template and previews receipt', async () => {
    const token = await adminToken();
    await request(app.getHttpServer())
      .patch('/admin/document-templates/order_receipt')
      .set('Authorization', `Bearer ${token}`)
      .send({ name: 'Order receipt (updated)' })
      .expect(200);

    const preview = await request(app.getHttpServer())
      .post('/admin/document-templates/order_receipt/preview')
      .set('Authorization', `Bearer ${token}`)
      .send({})
      .expect(201);
    expect(preview.body.html).toContain('Receipt');
  });
});