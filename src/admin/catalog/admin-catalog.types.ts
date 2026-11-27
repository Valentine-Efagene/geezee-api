import type { ProductDetailDto } from '../../catalog/catalog.types.js';

export type AdminProductListItem = {
  id: string;
  slug: string;
  name: string;
  texture: string;
  colour: string;
  laceType: string;
  isNewSeason: boolean;
  isPublished: boolean;
  imageUrl: string | null;
  priceKobo: number;
  stockTotal: number;
};

export type AdminProductDetailDto = ProductDetailDto & {
  isPublished: boolean;
  featuredSortOrder: number | null;
};