import { Inject, Injectable, NotFoundException } from '@nestjs/common';
import {
  and,
  asc,
  desc,
  eq,
  inArray,
  or,
  sql,
  type SQL,
} from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import {
  collections,
  productCollections,
  productMedia,
  products,
  productVariants,
} from '../db/schema.js';
import type {
  HomePayload,
  ProductDetailDto,
  ProductListItem,
} from './catalog.types.js';

export type ProductListQuery = {
  texture?: string;
  colour?: string;
  laceType?: string;
  collection?: string;
  sort?: 'newest' | 'price_asc' | 'price_desc';
  /** `coming_soon` | `published` — omit for both on storefront. */
  availability?: string;
};

@Injectable()
export class CatalogService {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  private async attachListMeta(
    rows: (typeof products.$inferSelect)[],
  ): Promise<ProductListItem[]> {
    if (rows.length === 0) return [];

    const ids = rows.map((r) => r.id);
    const mediaRows = await this.db
      .select()
      .from(productMedia)
      .where(inArray(productMedia.productId, ids))
      .orderBy(asc(productMedia.sortOrder));

    const variantRows = await this.db
      .select()
      .from(productVariants)
      .where(inArray(productVariants.productId, ids));

    const mediaByProduct = new Map<string, string>();
    for (const m of mediaRows) {
      if (!mediaByProduct.has(m.productId) && m.kind === 'image') {
        mediaByProduct.set(m.productId, m.url);
      }
    }

    const variantsByProduct = new Map<string, typeof variantRows>();
    for (const v of variantRows) {
      const list = variantsByProduct.get(v.productId) ?? [];
      list.push(v);
      variantsByProduct.set(v.productId, list);
    }

    const collectionRows = await this.db
      .select({
        productId: productCollections.productId,
        slug: collections.slug,
      })
      .from(productCollections)
      .innerJoin(
        collections,
        eq(collections.id, productCollections.collectionId),
      )
      .where(inArray(productCollections.productId, ids));

    const slugsByProduct = new Map<string, string[]>();
    for (const row of collectionRows) {
      const list = slugsByProduct.get(row.productId) ?? [];
      list.push(row.slug);
      slugsByProduct.set(row.productId, list);
    }

    return rows.map((p) => {
      const variants = variantsByProduct.get(p.id) ?? [];
      const comingSoon = p.status === 'coming_soon';
      const sellablePrices = variants
        .map((v) => v.priceKobo)
        .filter((p) => p > 0);
      const priceKobo = comingSoon
        ? 0
        : sellablePrices.length > 0
          ? Math.min(...sellablePrices)
          : 0;
      const maxPriceKobo = comingSoon
        ? 0
        : sellablePrices.length > 0
          ? Math.max(...sellablePrices)
          : 0;
      const inStock = comingSoon ? false : variants.some((v) => v.stock > 0);

      return {
        id: p.id,
        slug: p.slug,
        name: p.name,
        texture: p.texture,
        colour: p.colour,
        laceType: p.laceType,
        isNewSeason: p.isNewSeason,
        status: p.status,
        comingSoon,
        imageUrl: mediaByProduct.get(p.id) ?? null,
        priceKobo,
        maxPriceKobo,
        collectionSlugs: slugsByProduct.get(p.id) ?? [],
        inStock,
      };
    });
  }

  listProducts(query: ProductListQuery): Promise<ProductListItem[]> {
    return this.loadProducts(query);
  }

  private storefrontVisible(): SQL {
    return or(
      eq(products.status, 'published'),
      eq(products.status, 'coming_soon'),
    )!;
  }

  private async loadProducts(query: ProductListQuery): Promise<ProductListItem[]> {
    const conditions: SQL[] = [];
    if (query.availability === 'coming_soon') {
      conditions.push(eq(products.status, 'coming_soon'));
    } else if (query.availability === 'published') {
      conditions.push(eq(products.status, 'published'));
    } else {
      conditions.push(this.storefrontVisible());
    }

    if (query.texture) {
      conditions.push(
        eq(
          products.texture,
          query.texture as typeof products.$inferSelect.texture,
        ),
      );
    }
    if (query.colour) {
      conditions.push(eq(products.colour, query.colour));
    }
    if (query.laceType) {
      conditions.push(
        eq(
          products.laceType,
          query.laceType as typeof products.$inferSelect.laceType,
        ),
      );
    }

    let productIdsFilter: string[] | null = null;
    if (query.collection) {
      const [col] = await this.db
        .select()
        .from(collections)
        .where(eq(collections.slug, query.collection))
        .limit(1);
      if (!col) return [];
      const links = await this.db
        .select()
        .from(productCollections)
        .where(eq(productCollections.collectionId, col.id));
      productIdsFilter = links.map((l) => l.productId);
      if (productIdsFilter.length === 0) return [];
      conditions.push(inArray(products.id, productIdsFilter));
    }

    const rows = await this.db
      .select()
      .from(products)
      .where(and(...conditions))
      .orderBy(desc(products.createdAt));

    let items = await this.attachListMeta(rows);

    switch (query.sort) {
      case 'price_asc':
        items = [...items].sort((a, b) => a.priceKobo - b.priceKobo);
        break;
      case 'price_desc':
        items = [...items].sort((a, b) => b.priceKobo - a.priceKobo);
        break;
      default:
        break;
    }

    return items;
  }

  getProductBySlug(slug: string): Promise<ProductDetailDto> {
    return this.loadProductBySlug(slug);
  }

  private async loadProductBySlug(slug: string): Promise<ProductDetailDto> {
    const [product] = await this.db
      .select()
      .from(products)
      .where(
        and(
          eq(products.slug, slug),
          or(
            eq(products.status, 'published'),
            eq(products.status, 'coming_soon'),
          ),
        ),
      )
      .limit(1);

    if (!product) {
      throw new NotFoundException('Product not found');
    }

    const [media, variants, collectionLinks] = await Promise.all([
      this.db
        .select()
        .from(productMedia)
        .where(eq(productMedia.productId, product.id))
        .orderBy(asc(productMedia.sortOrder)),
      this.db
        .select()
        .from(productVariants)
        .where(eq(productVariants.productId, product.id))
        .orderBy(desc(productVariants.isDefault), asc(productVariants.priceKobo)),
      this.db
        .select({ slug: collections.slug })
        .from(productCollections)
        .innerJoin(
          collections,
          eq(collections.id, productCollections.collectionId),
        )
        .where(eq(productCollections.productId, product.id)),
    ]);

    return {
      id: product.id,
      slug: product.slug,
      name: product.name,
      description: product.description,
      careGuide: product.careGuide,
      deliveryInfo: product.deliveryInfo,
      texture: product.texture,
      colour: product.colour,
      laceType: product.laceType,
      isNewSeason: product.isNewSeason,
      status: product.status,
      comingSoon: product.status === 'coming_soon',
      media: media.map((m) => ({
        id: m.id,
        url: m.url,
        alt: m.alt,
        kind: m.kind,
      })),
      variants: variants.map((v) => ({
        id: v.id,
        sku: v.sku,
        label: v.label,
        length: v.length,
        density: v.density,
        priceKobo: v.priceKobo,
        stock: v.stock,
        isDefault: v.isDefault,
      })),
      collectionSlugs: collectionLinks.map((c) => c.slug),
    };
  }

  getHome(): Promise<HomePayload> {
    return this.loadHome();
  }

  private async loadHome(): Promise<HomePayload> {
    const storefrontVisible = or(
      eq(products.status, 'published'),
      eq(products.status, 'coming_soon'),
    );

    const [featuredRows, newRows] = await Promise.all([
      this.db
        .select()
        .from(products)
        .where(
          and(
            storefrontVisible,
            sql`${products.featuredSortOrder} is not null`,
          ),
        )
        .orderBy(asc(products.featuredSortOrder))
        .limit(6),
      this.db
        .select()
        .from(products)
        .where(and(storefrontVisible, eq(products.isNewSeason, true)))
        .orderBy(desc(products.createdAt))
        .limit(8),
    ]);

    const [featured, newThisSeason] = await Promise.all([
      this.attachListMeta(featuredRows),
      this.attachListMeta(newRows),
    ]);

    const editorialHero =
      'https://images.unsplash.com/photo-1522337360788-8b13dee7a37e?auto=format&fit=crop&w=1600&q=80';

    return {
      tagline: 'Made for the slay',
      heroImageUrl: editorialHero,
      featured,
      newThisSeason,
      trust: [
        {
          title: 'Quality you can see',
          body: 'Premium lace and hair, checked before every order ships.',
        },
        {
          title: 'Delivery across Nigeria',
          body: 'Clear fees at checkout. We ship to your door or pickup in Lagos.',
        },
        {
          title: 'Easy returns',
          body: 'Unopened units within 7 days. See our returns policy for details.',
        },
      ],
    };
  }

  async listCollections() {
    return this.db
      .select({
        slug: collections.slug,
        name: collections.name,
        description: collections.description,
      })
      .from(collections)
      .orderBy(asc(collections.sortOrder));
  }
}