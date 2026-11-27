import { Body, Controller, HttpCode, Post } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { CurrentUser } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import {
  changePasswordSchema,
  type ChangePasswordDto,
} from './auth.schemas.js';
import { EmailAuthService } from './email-auth.service.js';
import type { SessionUser } from './session-user.js';

@ApiTags('auth')
@Controller('auth')
export class AccountController {
  constructor(private readonly emailAuth: EmailAuthService) {}

  @Post('change-password')
  @Can.Anyone()
  @HttpCode(200)
  @ApiBearerAuth('access-token')
  @ApiOperation({ summary: 'Change password (requires Bearer token)' })
  async changePassword(
    @CurrentUser() user: SessionUser,
    @Body({ schema: changePasswordSchema }) body: ChangePasswordDto,
  ) {
    await this.emailAuth.changePassword(
      user.id,
      body.previousPassword,
      body.proposedPassword,
    );
    return { ok: true };
  }
}