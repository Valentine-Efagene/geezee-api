import { ConsoleLogger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { NestFactory } from '@nestjs/core';
import { ExpressAdapter } from '@nestjs/platform-express';
import type { Handler } from 'aws-lambda';
import express from 'express';
import { configure } from '@vendia/serverless-express';
import { configureNestApp, registerPaystackRawBody } from './configure-app.js';
import { ensureLambdaSecrets } from './config/ensure-lambda-secrets.js';
import type { Env } from './config/env.schema.js';

let cachedHandler: Handler | undefined;

async function bootstrap(): Promise<Handler> {
  await ensureLambdaSecrets();
  const { AppModule } = await import('./app.module.js');
  const isProd = process.env.NODE_ENV === 'production';
  const expressApp = express();
  registerPaystackRawBody(expressApp);
  const nestApp = await NestFactory.create(
    AppModule,
    new ExpressAdapter(expressApp),
    {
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
    },
  );
  const config = nestApp.get(ConfigService<Env, true>);
  configureNestApp(nestApp, config);
  await nestApp.init();
  return configure({ app: expressApp });
}

export const handler: Handler = async (event, context, callback) => {
  if (!cachedHandler) {
    cachedHandler = await bootstrap();
  }
  return cachedHandler(event, context, callback);
};