import { Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import {
  HttpClient,
  InjectHttpClient,
  toHttpException,
} from '@nestjs/http-client';
import type { Env } from '../config/env.schema.js';

type InitializeResponse = {
  status: boolean;
  message: string;
  data: {
    authorization_url: string;
    access_code: string;
    reference: string;
  };
};

@Injectable()
export class PaystackClient {
  constructor(
    @InjectHttpClient('paystack') private readonly http: HttpClient,
    private readonly config: ConfigService<Env, true>,
  ) {}

  async initializeTransaction(input: {
    email: string;
    amountKobo: number;
    reference: string;
    callbackUrl: string;
    metadata?: Record<string, unknown>;
  }): Promise<{ authorizationUrl: string }> {
    try {
      const { data } = await this.http.post<InitializeResponse>(
        '/transaction/initialize',
        {
          json: {
            email: input.email,
            amount: input.amountKobo,
            reference: input.reference,
            currency: 'NGN',
            callback_url: input.callbackUrl,
            metadata: input.metadata,
          },
        },
      );
      if (!data.status || !data.data?.authorization_url) {
        throw new Error(data.message || 'Paystack initialize failed');
      }
      return { authorizationUrl: data.data.authorization_url };
    } catch (error) {
      throw toHttpException(error);
    }
  }

  callbackUrl(): string {
    const base =
      this.config.get('CHECKOUT_CALLBACK_BASE_URL', { infer: true }) ??
      'http://localhost:3000';
    return `${base.replace(/\/$/, '')}/checkout/complete`;
  }
}