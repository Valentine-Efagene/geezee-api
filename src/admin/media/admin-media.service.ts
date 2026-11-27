import {
  BadRequestException,
  Injectable,
  ServiceUnavailableException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { PutObjectCommand, S3Client } from '@aws-sdk/client-s3';
import { getSignedUrl } from '@aws-sdk/s3-request-presigner';
import { randomUUID } from 'node:crypto';
import { extname } from 'node:path';
import type { Env } from '../../config/env.schema.js';
import type { UploadUrlDto } from './admin-media.schemas.js';

@Injectable()
export class AdminMediaService {
  private readonly s3 = new S3Client({});

  constructor(private readonly config: ConfigService<Env, true>) {}

  async createUploadUrl(dto: UploadUrlDto, stage: string) {
    const bucket = process.env.MEDIA_BUCKET?.trim();
    const cdnBase = process.env.MEDIA_CDN_BASE_URL?.trim();
    if (!bucket || !cdnBase) {
      throw new ServiceUnavailableException(
        'Media storage is not configured (MEDIA_BUCKET / MEDIA_CDN_BASE_URL)',
      );
    }

    const ext = extname(dto.filename).toLowerCase();
    const allowedExt = { 'image/jpeg': '.jpg', 'image/png': '.png', 'image/webp': '.webp' };
  const expectedExt = allowedExt[dto.contentType];
    if (ext && ext !== expectedExt) {
      throw new BadRequestException('Filename extension does not match content type');
    }

    const key = `products/${stage}/${randomUUID()}${expectedExt}`;
    const command = new PutObjectCommand({
      Bucket: bucket,
      Key: key,
      ContentType: dto.contentType,
      CacheControl: 'public, max-age=31536000, immutable',
    });

    const uploadUrl = await getSignedUrl(this.s3, command, { expiresIn: 600 });
    const publicUrl = `${cdnBase.replace(/\/$/, '')}/${key}`;

    return { uploadUrl, key, publicUrl, expiresIn: 600 };
  }
}