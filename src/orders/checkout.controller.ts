import { Body, Controller, Post, Req } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { Public } from '@nestjs/authentication';
import { Throttle } from '@nestjs/throttler';
import type { Request } from 'express';
import { OptionalAuthService } from '../auth/optional-auth.service.js';
import { checkoutSchema, type CheckoutDto } from './orders.schemas.js';
import { OrdersService } from './orders.service.js';

@ApiTags('checkout')
@Public()
@Controller()
export class CheckoutController {
  constructor(
    private readonly orders: OrdersService,
    private readonly optionalAuth: OptionalAuthService,
  ) {}

  @Post('checkout')
  @Throttle({ default: { limit: 20, ttl: 60_000 } })
  @ApiBearerAuth('access-token')
  @ApiOperation({ summary: 'Create a placed order (guest or signed-in)' })
  async checkout(@Body() body: CheckoutDto, @Req() req: Request) {
    checkoutSchema.parse(body);
    const user = await this.optionalAuth.userFromRequest(req);
    return this.orders.checkout(body, user);
  }
}