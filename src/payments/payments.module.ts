import { Module } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { HttpClientModule } from '@nestjs/http-client';
import type { Env } from '../config/env.schema.js';
import { PaystackClient } from './paystack.client.js';
import { PaymentsService } from './payments.service.js';

@Module({
  imports: [
    HttpClientModule.registerAsync({
      name: 'paystack',
      inject: [ConfigService],
      useFactory: (config: ConfigService<Env, true>) => ({
        baseUrl:
          config.get('PAYSTACK_API_URL', { infer: true }) ??
          'https://api.paystack.co',
        headers: {
          Authorization: `Bearer ${config.get('PAYSTACK_SECRET_KEY', { infer: true }) ?? ''}`,
        },
        timeout: '15s',
      }),
    }),
  ],
  providers: [PaystackClient, PaymentsService],
  exports: [PaymentsService, PaystackClient],
})
export class PaymentsModule {}