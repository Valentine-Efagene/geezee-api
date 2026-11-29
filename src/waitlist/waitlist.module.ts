import { Module } from '@nestjs/common';
import { NotificationsModule } from '../notifications/notifications.module.js';
import { WaitlistPublicController } from './waitlist-public.controller.js';
import { AdminWaitlistController } from './admin-waitlist.controller.js';
import { WaitlistService } from './waitlist.service.js';
import { CatalogAdminPolicy } from '../authorization/catalog-admin.policy.js';

@Module({
  imports: [NotificationsModule],
  controllers: [WaitlistPublicController, AdminWaitlistController],
  providers: [WaitlistService, CatalogAdminPolicy],
  exports: [WaitlistService],
})
export class WaitlistModule {}