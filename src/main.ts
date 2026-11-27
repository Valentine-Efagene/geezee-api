import { ConsoleLogger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { NestFactory } from '@nestjs/core';
import { AppModule } from './app.module.js';
import { configureNestApp } from './configure-app.js';
import type { Env } from './config/env.schema.js';

async function bootstrap() {
  const isProd = process.env.NODE_ENV === 'production';
  const app = await NestFactory.create(AppModule, {
    bufferLogs: true,
    logger: new ConsoleLogger({
      json: isProd,
      redact: [
        'password',
        'previousPassword',
        'proposedPassword',
        'refreshToken',
        'accessToken',
        'authorization',
      ],
    }),
  });
  const config = app.get(ConfigService<Env, true>);
  configureNestApp(app, config);
  await app.listen(config.get('PORT', { infer: true }));
}
await bootstrap();