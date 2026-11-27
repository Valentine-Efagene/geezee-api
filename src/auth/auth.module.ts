import { Module } from '@nestjs/common';
import { AccountController } from './account.controller.js';
import { AuthController } from './auth.controller.js';
import { CredentialsService } from './credentials.service.js';
import { DrizzleRefreshTokenStore } from './drizzle-refresh-token.store.js';
import { EmailAuthService } from './email-auth.service.js';
import { JwtAuth } from './jwt-auth.provider.js';
import { MeController } from './me.controller.js';
import { OptionalAuthService } from './optional-auth.service.js';
import { UsersModule } from '../users/users.module.js';
import { NotificationsModule } from '../notifications/notifications.module.js';

@Module({
  imports: [UsersModule, NotificationsModule],
  controllers: [AuthController, AccountController, MeController],
  providers: [
    JwtAuth,
    CredentialsService,
    EmailAuthService,
    DrizzleRefreshTokenStore,
    OptionalAuthService,
  ],
  exports: [OptionalAuthService, JwtAuth],
})
export class AuthModule {}