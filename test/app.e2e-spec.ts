import { Test, type TestingModule } from '@nestjs/testing';
import { INestApplication } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import request from 'supertest';
import { AppModule } from '../src/app.module.js';
import { configureNestApp } from '../src/configure-app.js';
import type { Env } from '../src/config/env.schema.js';
import { DRIZZLE, type DrizzleDb } from '../src/db/db.module.js';
import { createPgliteDb } from './pglite-db.js';

describe('App (e2e)', () => {
  let app: INestApplication;
  let closeDb: () => Promise<void>;

  beforeAll(async () => {
    const pglite = await createPgliteDb();
    closeDb = pglite.close;

    const moduleFixture: TestingModule = await Test.createTestingModule({
      imports: [AppModule],
    })
      .overrideProvider(DRIZZLE)
      .useValue(pglite.db)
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

  it('GET /home', () =>
    request(app.getHttpServer()).get('/home').expect(200));
});