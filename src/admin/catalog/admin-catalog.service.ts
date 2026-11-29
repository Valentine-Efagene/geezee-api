import {
  ConflictException,
  Inject,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import { and, asc, desc, eq, inArray } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../../db/db.module.js';
import {
  collections,
  productCollections,
  productMedia,
  products,
  productVariants,
} from '../../db/schema.js';
import type {
  AddMediaDto,
  CreateProductDto,
  PatchVariantDto,
  SetCollectionsDto,
  UpdateProductDto,
} from './admin-catalog.schemas.js';
import type {
  AdminProductDetailDto,
  AdminProductListItem,
} from './admin-catalog.types.js';
import { createVariantSchema } from './admin-catalog.schemas.js';

@Injectable()
export class AdminCatalogService {
  constructor(@Inject(DRIZZLE) private readonly db: DrizzleDb) {}

  async listProducts(): Promise<AdminProductListItem[]> {
    const rows = await this.db
      .select()
      .from(products)
      .orderBy(desc(products.createdAt));
    return this.attachAdminListMeta(rows);
  }

  async getProduct(id: string): Promise<AdminProductDetailDto> {
    const [product] = await this.db
      .select()
      .from(products)
      .where(eq(products.id, id))
      .limit(1);
    if (!product) throw new NotFoundException('Product not found');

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
      isPublished: product.isPublished,
      featuredSortOrder: product.featuredSortOrder,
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

  async createProduct(dto: CreateProductDto): Promise<AdminProductDetailDto> {
    const existing = await this.db
      .select({ id: products.id })
      .from(products)
      .where(eq(products.slug, dto.slug))
      .limit(1);
    if (existing.length) {
      throw new ConflictException('Slug already in use');
    }

    const productId = randomUUID();
    await this.db.insert(products).values({
      id: productId,
      slug: dto.slug,
      name: dto.name,
      description: dto.description ?? null,
      careGuide: dto.careGuide ?? null,
      deliveryInfo: dto.deliveryInfo ?? null,
      texture: dto.texture,
      colour: dto.colour,
      laceType: dto.laceType,
      isNewSeason: dto.isNewSeason ?? false,
      isPublished: dto.isPublished ?? false,
      featuredSortOrder: dto.featuredSortOrder ?? null,
    });

    await this.insertVariants(productId, dto.variants);
    if (dto.collectionSlugs?.length) {
      await this.replaceCollections(productId, {
        collectionSlugs: dto.collectionSlugs,
      });
    }

    return this.getProduct(productId);
  }

  async updateProduct(
    id: string,
    dto: UpdateProductDto,
  ): Promise<AdminProductDetailDto> {
    const [product] = await this.db
      .select()
      .from(products)
      .where(eq(products.id, id))
      .limit(1);
    if (!product) throw new NotFoundException('Product not found');

    if (dto.slug && dto.slug !== product.slug) {
      const clash = await this.db
        .select({ id: products.id })
        .from(products)
        .where(eq(products.slug, dto.slug))
        .limit(1);
      if (clash.length) throw new ConflictException('Slug already in use');
    }

    const { variants, collectionSlugs, ...fields } = dto;

    if (Object.keys(fields).length > 0) {
      await this.db
        .update(products)
        .set(fields)
        .where(eq(products.id, id));
    }

    if (variants) {
      await this.db
        .delete(productVariants)
        .where(eq(productVariants.productId, id));
      await this.insertVariants(id, variants);
    }

    if (collectionSlugs) {
      await this.replaceCollections(id, { collectionSlugs });
    }

    return this.getProduct(id);
  }

  async deleteProduct(id: string): Promise<void> {
    const deleted = await this.db
      .delete(products)
      .where(eq(products.id, id))
      .returning();
    if (!deleted.length) throw new NotFoundException('Product not found');
  }

  async addVariant(
    productId: string,
    dto: import('./admin-catalog.schemas.js').CreateProductDto['variants'][0],
  ) {
    await this.ensureProduct(productId);
    const parsed = createVariantSchema.parse(dto);
    const id = randomUUID();
    await this.db.insert(productVariants).values({
      id,
      productId,
      sku: parsed.sku,
      label: parsed.label,
      length: parsed.length ?? null,
      density: parsed.density ?? null,
      priceKobo: parsed.priceKobo,
      stock: parsed.stock ?? 0,
      isDefault: parsed.isDefault ?? false,
    });
    return this.getProduct(productId);
  }

  async patchVariant(
    productId: string,
    variantId: string,
    dto: PatchVariantDto,
  ) {
    await this.ensureProduct(productId);
    const updated = await this.db
      .update(productVariants)
      .set(dto)
      .where(
        and(
          eq(productVariants.id, variantId),
          eq(productVariants.productId, productId),
        ),
      )
      .returning();
    if (!updated.length) throw new NotFoundException('Variant not found');
    return this.getProduct(productId);
  }

  async deleteVariant(productId: string, variantId: string) {
    await this.ensureProduct(productId);
    const deleted = await this.db
      .delete(productVariants)
      .where(
        and(
          eq(productVariants.id, variantId),
          eq(productVariants.productId, productId),
        ),
      )
      .returning();
    if (!deleted.length) throw new NotFoundException('Variant not found');
    return this.getProduct(productId);
  }

  async addMedia(productId: string, dto: AddMediaDto) {
    await this.ensureProduct(productId);
    const id = randomUUID();
    await this.db.insert(productMedia).values({
      id,
      productId,
      url: dto.url,
      alt: dto.alt ?? null,
      kind: dto.kind,
      sortOrder: dto.sortOrder,
    });
    return this.getProduct(productId);
  }

  async deleteMedia(productId: string, mediaId: string) {
    await this.ensureProduct(productId);
    const deleted = await this.db
      .delete(productMedia)
      .where(
        and(eq(productMedia.id, mediaId), eq(productMedia.productId, productId)),
      )
      .returning();
    if (!deleted.length) throw new NotFoundException('Media not found');
    return this.getProduct(productId);
  }

  async patchMedia(
    productId: string,
    mediaId: string,
    dto: import('./admin-catalog.schemas.js').PatchMediaDto,
  ) {
    await this.ensureProduct(productId);
    const updated = await this.db
      .update(productMedia)
      .set(dto)
      .where(
        and(eq(productMedia.id, mediaId), eq(productMedia.productId, productId)),
      )
      .returning();
    if (!updated.length) throw new NotFoundException('Media not found');
    return this.getProduct(productId);
  }

  async reorderMedia(
    productId: string,
    dto: import('./admin-catalog.schemas.js').ReorderMediaDto,
  ) {
    await this.ensureProduct(productId);
    const existing = await this.db
      .select({ id: productMedia.id })
      .from(productMedia)
      .where(eq(productMedia.productId, productId));
    const idSet = new Set(existing.map((r) => r.id));
    if (dto.mediaIds.some((id) => !idSet.has(id))) {
      throw new NotFoundException('Unknown media on this product');
    }
    await this.db.transaction(async (tx) => {
      for (const [index, id] of dto.mediaIds.entries()) {
        await tx
          .update(productMedia)
          .set({ sortOrder: index })
          .where(
            and(eq(productMedia.id, id), eq(productMedia.productId, productId)),
          );
      }
    });
    return this.getProduct(productId);
  }

  async listCollections() {
    return this.db
      .select({
        id: collections.id,
        slug: collections.slug,
        name: collections.name,
        sortOrder: collections.sortOrder,
      })
      .from(collections)
      .orderBy(asc(collections.sortOrder));
  }

  async replaceCollections(productId: string, dto: SetCollectionsDto) {
    await this.ensureProduct(productId);
    await this.db
      .delete(productCollections)
      .where(eq(productCollections.productId, productId));

    if (dto.collectionSlugs.length === 0) return;

    const cols = await this.db
      .select()
      .from(collections)
      .where(inArray(collections.slug, dto.collectionSlugs));
    if (cols.length !== dto.collectionSlugs.length) {
      throw new NotFoundException('One or more collections not found');
    }

    await this.db.insert(productCollections).values(
      cols.map((c) => ({ productId, collectionId: c.id })),
    );
  }

  private async ensureProduct(id: string) {
    const [row] = await this.db
      .select({ id: products.id })
      .from(products)
      .where(eq(products.id, id))
      .limit(1);
    if (!row) throw new NotFoundException('Product not found');
  }

  private async insertVariants(
    productId: string,
    variants: CreateProductDto['variants'],
  ) {
    for (const [index, v] of variants.entries()) {
      await this.db.insert(productVariants).values({
        id: randomUUID(),
        productId,
        sku: v.sku,
        label: v.label,
        length: v.length ?? null,
        density: v.density ?? null,
        priceKobo: v.priceKobo,
        stock: v.stock ?? 0,
        isDefault: v.isDefault ?? index === 0,
      });
    }
  }

  private async attachAdminListMeta(
    rows: (typeof products.$inferSelect)[],
  ): Promise<AdminProductListItem[]> {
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

    return rows.map((p) => {
      const vars = variantsByProduct.get(p.id) ?? [];
      const stockTotal = vars.reduce((s, v) => s + v.stock, 0);
      const priceKobo =
        vars.length > 0 ? Math.min(...vars.map((v) => v.priceKobo)) : 0;
      return {
        id: p.id,
        slug: p.slug,
        name: p.name,
        texture: p.texture,
        colour: p.colour,
        laceType: p.laceType,
        isNewSeason: p.isNewSeason,
        isPublished: p.isPublished,
        imageUrl: mediaByProduct.get(p.id) ?? null,
        priceKobo,
        stockTotal,
      };
    });
  }
}