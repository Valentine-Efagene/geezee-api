import { Test, type TestingModule } from '@nestjs/testing';
import { INestApplication } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import request from 'supertest';
import { AppModule } from '../src/app.module.js';
import { configureNestApp } from '../src/configure-app.js';
import type { Env } from '../src/config/env.schema.js';
import { DRIZZLE, type DrizzleDb } from '../src/db/db.module.js';
import { createPgliteDb } from './pglite-db.js';

describe('Auth (e2e)', () => {
  let app: INestApplication;
  let db: DrizzleDb;
  let closeDb: () => Promise<void>;

  beforeAll(async () => {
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
  });

  afterAll(async () => {
    await app?.close();
    await closeDb?.();
  });

  it('GET /health/live', () =>
    request(app.getHttpServer()).get('/health/live').expect(200));

  it('GET /health/ready', () =>
    request(app.getHttpServer()).get('/health/ready').expect(200));

  it('GET /me without token returns 401', () =>
    request(app.getHttpServer()).get('/me').expect(401));

  it('sign-up, token, me, refresh rotation', async () => {
    const email = `e2e-${Date.now()}@example.com`;
    const password = 'secure-pass-12';

    await request(app.getHttpServer())
      .post('/auth/sign-up')
      .send({ email, password })
      .expect(201);

    const tokenRes = await request(app.getHttpServer())
      .post('/auth/token')
      .send({ email, password })
      .expect(200);

    const { accessToken, refreshToken } = tokenRes.body as {
      accessToken: string;
      refreshToken: string;
    };

    await request(app.getHttpServer())
      .get('/me')
      .set('Authorization', `Bearer ${accessToken}`)
      .expect(200)
      .expect(({ body }) => {
        expect(body.email).toBe(email);
      });

    const refreshed = await request(app.getHttpServer())
      .post('/auth/token/refresh')
      .send({ refreshToken })
      .expect(200);

    const newRefresh = (refreshed.body as { refreshToken: string }).refreshToken;
    expect(newRefresh).not.toBe(refreshToken);

    await request(app.getHttpServer())
      .post('/auth/token/refresh')
      .send({ refreshToken })
      .expect(401);
  });
});