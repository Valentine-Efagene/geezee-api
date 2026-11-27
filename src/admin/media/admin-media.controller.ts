import { Body, Controller, Post } from '@nestjs/common';
import { CurrentUser } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { ConfigService } from '@nestjs/config';
import { MediaAdminPolicy } from '../../authorization/media-admin.policy.js';
import type { SessionUser } from '../../auth/session-user.js';
import type { Env } from '../../config/env.schema.js';
import { uploadUrlSchema, type UploadUrlDto } from './admin-media.schemas.js';
import { AdminMediaService } from './admin-media.service.js';

@ApiTags('admin')
@ApiBearerAuth('access-token')
@Controller('admin/media')
export class AdminMediaController {
  constructor(
    private readonly media: AdminMediaService,
    private readonly config: ConfigService<Env, true>,
  ) {}

  @Post('upload-url')
  @Can(MediaAdminPolicy, 'upload')
  @ApiOperation({ summary: 'Presigned PUT URL for product image upload' })
  createUploadUrl(
    @Body({ schema: uploadUrlSchema }) body: UploadUrlDto,
    @CurrentUser() _user: SessionUser,
  ) {
    const stage = this.config.get('STAGE', { infer: true });
    return this.media.createUploadUrl(body, stage);
  }
}