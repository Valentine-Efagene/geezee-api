import type { INestApplication } from '@nestjs/common';
import type { ConfigService } from '@nestjs/config';
import type { Env } from './config/env.schema.js';
import { setupOpenApi } from './swagger.js';

export function configureNestApp(
  app: INestApplication,
  config: ConfigService<Env, true>,
): void {
  app.useSecurityHeaders();
  app.enableShutdownHooks();

  const express = app.getHttpAdapter().getInstance();
  if (typeof express.set === 'function') {
    express.set('trust proxy', 1);
  }

  const origins = config.get('CORS_ORIGINS', { infer: true });
  if (origins.length > 0) {
    app.enableCors({ origin: origins });
  }

  setupOpenApi(app);
}