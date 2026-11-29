import { Body, Controller, HttpCode, Param, Post } from '@nestjs/common';
import { Public } from '@nestjs/authentication';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Throttle, minutes } from '@nestjs/throttler';
import { WaitlistService } from './waitlist.service.js';
import { joinWaitlistSchema, type JoinWaitlistDto } from './waitlist.schemas.js';

@ApiTags('catalog')
@Public()
@Controller('products')
export class WaitlistPublicController {
  constructor(private readonly waitlist: WaitlistService) {}

  @Post(':slug/waitlist')
  @HttpCode(201)
  @Throttle({ default: { limit: 10, ttl: minutes(15) } })
  @ApiOperation({ summary: 'Join product waitlist (coming soon only)' })
  join(@Param('slug') slug: string, @Body() body: JoinWaitlistDto) {
    joinWaitlistSchema.parse(body);
    return this.waitlist.joinBySlug(slug, body);
  }
}