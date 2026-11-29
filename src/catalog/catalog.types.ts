export type ProductStatus = 'draft' | 'coming_soon' | 'published';

export type ProductListItem = {
  id: string;
  slug: string;
  name: string;
  texture: string;
  colour: string;
  laceType: string;
  isNewSeason: boolean;
  status: ProductStatus;
  comingSoon: boolean;
  imageUrl: string | null;
  /** Lowest variant price (sort + display). */
  priceKobo: number;
  maxPriceKobo: number;
  collectionSlugs: string[];
  inStock: boolean;
};

export type ProductVariantDto = {
  id: string;
  sku: string;
  label: string;
  length: string | null;
  density: string | null;
  priceKobo: number;
  stock: number;
  isDefault: boolean;
};

export type ProductDetailDto = {
  id: string;
  slug: string;
  name: string;
  description: string | null;
  careGuide: string | null;
  deliveryInfo: string | null;
  texture: string;
  colour: string;
  laceType: string;
  isNewSeason: boolean;
  status: ProductStatus;
  comingSoon: boolean;
  media: { id: string; url: string; alt: string | null; kind: string }[];
  variants: ProductVariantDto[];
  collectionSlugs: string[];
};

export type HomePayload = {
  tagline: string;
  heroImageUrl: string;
  featured: ProductListItem[];
  newThisSeason: ProductListItem[];
  trust: { title: string; body: string }[];
};