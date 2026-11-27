import type { INestApplication } from '@nestjs/common';
import type { ConfigService } from '@nestjs/config';
import express from 'express';
import type { Env } from './config/env.schema.js';
import { setupOpenApi } from './swagger.js';

declare module 'express-serve-static-core' {
  interface Request {
    rawBody?: Buffer;
  }
}

export function registerPaystackRawBody(expressApp: express.Express): void {
  expressApp.use(
    '/webhooks/paystack',
    express.raw({ type: 'application/json' }),
    (req, _res, next) => {
      const buf = req.body;
      if (Buffer.isBuffer(buf)) {
        req.rawBody = buf;
      }
      next();
    },
  );
}

export function configureNestApp(
  app: INestApplication,
  config: ConfigService<Env, true>,
): void {
  app.useSecurityHeaders();
  app.enableShutdownHooks();

  const expressApp = app.getHttpAdapter().getInstance() as express.Express;
  if (typeof expressApp.set === 'function') {
    expressApp.set('trust proxy', 1);
  }
  registerPaystackRawBody(expressApp);

  const origins = config.get('CORS_ORIGINS', { infer: true });
  if (origins.length > 0) {
    app.enableCors({ origin: origins });
  }

  setupOpenApi(app);
}