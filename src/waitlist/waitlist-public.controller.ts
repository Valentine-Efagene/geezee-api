import { Body, Controller, Param, Post, Res } from '@nestjs/common';
import type { Response } from 'express';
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
  @Throttle({ default: { limit: 10, ttl: minutes(15) } })
  @ApiOperation({ summary: 'Join product waitlist (coming soon only)' })
  async join(
    @Param('slug') slug: string,
    @Body() body: JoinWaitlistDto,
    @Res({ passthrough: true }) res: Response,
  ) {
    joinWaitlistSchema.parse(body);
    const result = await this.waitlist.joinBySlug(slug, body);
    res.status(result.alreadyJoined ? 200 : 201);
    return result;
  }
}