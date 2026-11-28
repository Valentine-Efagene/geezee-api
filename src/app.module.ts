import { Module } from '@nestjs/common';
import { APP_FILTER, APP_GUARD, APP_PIPE, HttpAdapterHost } from '@nestjs/core';
import { AuroraResumeExceptionFilter } from './common/aurora-resume-exception.filter.js';
import { StandardSchemaValidationPipe } from '@nestjs/common';
import { ConfigModule, ConfigService } from '@nestjs/config';
import { AuthenticationModule } from '@nestjs/authentication';
import { AuthorizationModule } from '@nestjs/authorization';
import {
  minutes,
  normalizeIp,
  ThrottlerGuard,
  ThrottlerModule,
} from '@nestjs/throttler';
import { accountEmail } from './auth/account-email.js';
import { AuthModule } from './auth/auth.module.js';
import './auth/session-user.js';
import { CatalogModule } from './catalog/catalog.module.js';
import { validateEnv, type Env } from './config/env.schema.js';
import { DbModule } from './db/db.module.js';
import { HealthModule } from './health/health.module.js';
import { AdminModule } from './admin/admin.module.js';
import { NotificationsModule } from './notifications/notifications.module.js';
import { GeoModule } from './geo/geo.module.js';
import { SettingsModule } from './settings/settings.module.js';
import { OrdersModule } from './orders/orders.module.js';

type DurationTtl = `${number}${'ms' | 's' | 'm' | 'h' | 'd'}`;

@Module({
  imports: [
    ConfigModule.forRoot({
      isGlobal: true,
      envFilePath: ['.env.local', '.env'],
      ignoreEnvFile: process.env.NODE_ENV === 'test',
      validate: validateEnv,
    }),
    DbModule,
    ThrottlerModule.forRoot([
      { name: 'default', ttl: minutes(1), limit: 100 },
      {
        name: 'account',
        ttl: minutes(15),
        limit: 5,
        skipIf: (context) => !accountEmail(context.switchToHttp().getRequest()),
        getTracker: (req) => `${accountEmail(req)}|${normalizeIp(req.ip)}`,
      },
    ]),
    AuthenticationModule.forRootAsync({
      imports: [ConfigModule],
      inject: [ConfigService],
      useFactory: (config: ConfigService<Env, true>) => ({
        accessToken: {
          key: config.get('JWT_SECRET', { infer: true }),
          issuer: 'geezee-api',
          audience: 'geezee-api',
          ttl: config.get('JWT_ACCESS_TTL', { infer: true }) as DurationTtl,
        },
        refreshToken: { ttl: '30d', absoluteTtl: '90d' },
        ...(config.get('NODE_ENV', { infer: true }) === 'test'
          ? { password: { logN: 10 as const } }
          : {}),
      }),
    }),
    AuthorizationModule.forRoot(),
    HealthModule,
    AuthModule,
    CatalogModule,
    AdminModule,
    NotificationsModule,
    GeoModule,
    SettingsModule,
    OrdersModule,
  ],
  providers: [
    { provide: APP_GUARD, useClass: ThrottlerGuard },
    { provide: APP_PIPE, useClass: StandardSchemaValidationPipe },
    {
      provide: APP_FILTER,
      useFactory: (httpAdapterHost: HttpAdapterHost) =>
        new AuroraResumeExceptionFilter(httpAdapterHost),
      inject: [HttpAdapterHost],
    },
  ],
})
export class AppModule {}