import { Injectable } from '@nestjs/common';
import type { Order } from '../db/schema.js';
import { PaystackClient } from './paystack.client.js';

@Injectable()
export class PaymentsService {
  constructor(private readonly paystack: PaystackClient) {}

  async startPayment(order: Order) {
    const reference = order.paystackReference?.trim() || order.id;
    const { authorizationUrl } = await this.paystack.initializeTransaction({
      email: order.customerEmail,
      amountKobo: order.totalKobo,
      reference,
      callbackUrl: this.paystack.callbackUrl(),
      metadata: {
        orderId: order.id,
        customerName: order.customerName,
      },
    });
    return { checkoutUrl: authorizationUrl };
  }
}