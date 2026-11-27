import { Module } from '@nestjs/common';
import { AdminModule } from '../admin/admin.module.js';
import { EmailDeliveryService } from './email-delivery.service.js';
import { TransactionalEmailService } from './transactional-email.service.js';

@Module({
  imports: [AdminModule],
  providers: [EmailDeliveryService, TransactionalEmailService],
  exports: [EmailDeliveryService, TransactionalEmailService],
})
export class NotificationsModule {}