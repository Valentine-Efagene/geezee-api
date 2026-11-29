import type { ProductDetailDto, ProductStatus } from '../../catalog/catalog.types.js';

export type AdminProductListItem = {
  id: string;
  slug: string;
  name: string;
  texture: string;
  colour: string;
  laceType: string;
  isNewSeason: boolean;
  isPublished: boolean;
  status: ProductStatus;
  imageUrl: string | null;
  priceKobo: number;
  stockTotal: number;
  waitlistCount: number;
};

export type AdminProductDetailDto = ProductDetailDto & {
  isPublished: boolean;
  featuredSortOrder: number | null;
  waitlistCount: number;
  canNotifyWaitlist: boolean;
};