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

type VerifyResponse = {
  status: boolean;
  message: string;
  data: {
    id: number;
    status: string;
    reference: string;
    amount: number;
  };
};

type SettlementRow = {
  id: number;
  status: string;
  total_amount?: number;
  effective_amount?: number;
  total_fees?: number;
  total_processed?: number;
};

type SettlementListResponse = {
  status: boolean;
  message: string;
  data: SettlementRow[];
  meta: {
    page: number;
    pageCount: number;
    perPage: number;
  };
};

export type PaystackSettlementRow = SettlementRow;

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

  async verifyTransaction(reference: string): Promise<{
    id: number;
    status: string;
    amountKobo: number;
    reference: string;
  } | null> {
    try {
      const { data } = await this.http.get<VerifyResponse>(
        `/transaction/verify/${encodeURIComponent(reference)}`,
      );
      if (!data.status || !data.data) {
        return null;
      }
      return {
        id: data.data.id,
        status: data.data.status,
        amountKobo: data.data.amount,
        reference: data.data.reference,
      };
    } catch {
      return null;
    }
  }

  async listSuccessfulSettlements(input?: {
    perPage?: number;
    maxPages?: number;
  }): Promise<SettlementRow[]> {
    const perPage = Math.min(input?.perPage ?? 50, 100);
    const maxPages = input?.maxPages ?? 40;
    const rows: SettlementRow[] = [];
    let page = 1;
    let pageCount = 1;
    try {
      while (page <= pageCount && page <= maxPages) {
        const { data } = await this.http.get<SettlementListResponse>(
          '/settlement',
          {
            query: {
              status: 'success',
              perPage,
              page,
            },
          },
        );
        if (!data.status || !Array.isArray(data.data)) {
          break;
        }
        rows.push(...data.data.filter((row) => row.status === 'success'));
        pageCount = Math.max(1, Number(data.meta?.pageCount ?? 1));
        page += 1;
      }
      return rows;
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