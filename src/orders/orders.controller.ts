import {
  Body,
  Controller,
  Get,
  Param,
  Post,
  Query,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiQuery, ApiTags } from '@nestjs/swagger';
import { CurrentUser, Public } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import { SkipThrottle, Throttle } from '@nestjs/throttler';
import type { SessionUser } from '../auth/session-user.js';
import { PaymentsService } from '../payments/payments.service.js';
import {
  startPaymentSchema,
  type StartPaymentDto,
} from './orders.schemas.js';
import { OrdersService } from './orders.service.js';

@ApiTags('orders')
@Controller('orders')
export class OrdersController {
  constructor(
    private readonly orders: OrdersService,
    private readonly payments: PaymentsService,
  ) {}

  @Public()
  @SkipThrottle()
  @Get('by-reference/:reference')
  @ApiOperation({ summary: 'Look up order by Paystack reference and phone' })
  @ApiQuery({ name: 'phone', required: true })
  byReference(@Param('reference') reference: string, @Query('phone') phone: string) {
    return this.orders.findByReference(reference, phone);
  }

  @Get('mine')
  @Can.Anyone()
  @ApiBearerAuth('access-token')
  @ApiOperation({ summary: 'List orders for signed-in user' })
  mine(@CurrentUser() user: SessionUser) {
    return this.orders.findMine(user.id);
  }

  @Public()
  @Post(':id/payment')
  @Throttle({ default: { limit: 30, ttl: 60_000 } })
  @ApiOperation({ summary: 'Start Paystack payment for a placed order' })
  async startPayment(
    @Param('id') id: string,
    @Body() body: StartPaymentDto,
  ) {
    startPaymentSchema.parse(body);
    const order = await this.orders.startPayment(id, body.paymentAccessToken);
    return this.payments.startPayment(order);
  }
}