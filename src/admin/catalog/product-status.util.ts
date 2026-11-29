import { BadRequestException } from '@nestjs/common';
import type { CreateProductDto } from './admin-catalog.schemas.js';

export type ProductStatus = 'draft' | 'coming_soon' | 'published';

export function resolveProductStatus(
  dto: Pick<CreateProductDto, 'status' | 'isPublished'>,
): ProductStatus {
  if (dto.status) return dto.status;
  if (dto.isPublished === true) return 'published';
  return 'draft';
}

export function assertVariantsForStatus(
  status: ProductStatus,
  variants: CreateProductDto['variants'] | undefined,
) {
  const list = variants ?? [];
  if (status === 'published') {
    if (list.length === 0) {
      throw new BadRequestException(
        'Published products need at least one variant with price and stock',
      );
    }
    for (const v of list) {
      if (v.priceKobo <= 0) {
        throw new BadRequestException('Published variants need a price above zero');
      }
    }
    return;
  }
  if (status === 'coming_soon') {
    for (const v of list) {
      if (v.priceKobo > 0) {
        throw new BadRequestException(
          'Coming soon products should not have sale prices yet',
        );
      }
    }
  }
}

export function isPublishedFlag(status: ProductStatus): boolean {
  return status === 'published';
}