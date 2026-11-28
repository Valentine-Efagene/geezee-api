import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { GeoModule } from '../geo/geo.module.js';
import { LocationModule } from '../location/location.module.js';
import { NotificationsModule } from '../notifications/notifications.module.js';
import { PaymentsModule } from '../payments/payments.module.js';
import { PaystackWebhooksController } from '../payments/paystack-webhooks.controller.js';
import { LedgerModule } from '../ledger/ledger.module.js';
import { SettingsModule } from '../settings/settings.module.js';
import { CheckoutController } from './checkout.controller.js';
import { OrdersController } from './orders.controller.js';
import { OrdersService } from './orders.service.js';

@Module({
  imports: [
    AuthModule,
    GeoModule,
    LocationModule,
    SettingsModule,
    NotificationsModule,
    PaymentsModule,
    LedgerModule,
  ],
  controllers: [
    CheckoutController,
    OrdersController,
    PaystackWebhooksController,
  ],
  providers: [OrdersService],
  exports: [OrdersService],
})
export class OrdersModule {}