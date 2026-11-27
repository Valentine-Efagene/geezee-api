import { Controller, Get } from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { CurrentUser } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import type { SessionUser } from './session-user.js';

@ApiTags('auth')
@Controller()
export class MeController {
  @Get('me')
  @Can.Anyone()
  @ApiBearerAuth('access-token')
  @ApiOperation({ summary: 'Current signed-in user' })
  me(@CurrentUser() user: SessionUser) {
    return user;
  }
}