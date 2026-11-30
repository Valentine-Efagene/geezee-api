import {
  ConflictException,
  Inject,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import { and, asc, eq, isNull, sql } from 'drizzle-orm';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import { productVariants, productWaitlist, products } from '../db/schema.js';
import type { JoinWaitlistDto } from './waitlist.schemas.js';
import { TransactionalEmailService } from '../notifications/transactional-email.service.js';
import { ConfigService } from '@nestjs/config';
import type { Env } from '../config/env.schema.js';

function isPostgresUniqueViolation(err: unknown): boolean {
  let current: unknown = err;
  for (let depth = 0; depth < 4 && current; depth += 1) {
    if (typeof current !== 'object') break;
    const code =
      'code' in current ? String((current as { code: unknown }).code) : '';
    if (code === '23505') return true;
    current =
      'cause' in current ? (current as { cause: unknown }).cause : undefined;
  }
  return false;
}

@Injectable()
export class WaitlistService {
  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly emails: TransactionalEmailService,
    private readonly config: ConfigService<Env, true>,
  ) {}

  async joinBySlug(slug: string, dto: JoinWaitlistDto) {
    const [product] = await this.db
      .select({ id: products.id, name: products.name, status: products.status })
      .from(products)
      .where(eq(products.slug, slug))
      .limit(1);
    if (!product || product.status !== 'coming_soon') {
      throw new NotFoundException('Product not found');
    }
    return this.join(product.id, dto);
  }

  async join(productId: string, dto: JoinWaitlistDto) {
    const email = dto.email.trim().toLowerCase();
    const [product] = await this.db
      .select({ id: products.id, status: products.status })
      .from(products)
      .where(eq(products.id, productId))
      .limit(1);
    if (!product || product.status !== 'coming_soon') {
      throw new NotFoundException('Product not found');
    }

    const [existing] = await this.db
      .select({ id: productWaitlist.id, email: productWaitlist.email })
      .from(productWaitlist)
      .where(
        and(
          eq(productWaitlist.productId, productId),
          eq(sql`lower(${productWaitlist.email})`, email),
        ),
      )
      .limit(1);
    if (existing) {
      return { id: existing.id, email: existing.email, alreadyJoined: true };
    }

    try {
      const [row] = await this.db
        .insert(productWaitlist)
        .values({
          id: randomUUID(),
          productId,
          name: dto.name.trim(),
          email,
          phone: dto.phone?.trim() || null,
          preferredLength: dto.preferredLength?.trim() || null,
        })
        .returning();
      return { id: row!.id, email: row!.email, alreadyJoined: false };
    } catch (err) {
      if (isPostgresUniqueViolation(err)) {
        const [row] = await this.db
          .select({ id: productWaitlist.id, email: productWaitlist.email })
          .from(productWaitlist)
          .where(
            and(
              eq(productWaitlist.productId, productId),
              eq(sql`lower(${productWaitlist.email})`, email),
            ),
          )
          .limit(1);
        if (row) {
          return { id: row.id, email: row.email, alreadyJoined: true };
        }
        throw new ConflictException(
          'You are already on the waitlist for this product',
        );
      }
      throw err;
    }
  }

  async countForProduct(productId: string) {
    const [row] = await this.db
      .select({ count: sql<number>`count(*)::int` })
      .from(productWaitlist)
      .where(eq(productWaitlist.productId, productId));
    return Number(row?.count ?? 0);
  }

  async listForProduct(productId: string) {
    return this.db
      .select()
      .from(productWaitlist)
      .where(eq(productWaitlist.productId, productId))
      .orderBy(asc(productWaitlist.createdAt));
  }

  async notifyWaitlist(productId: string): Promise<{
    attempted: number;
    sent: number;
    failed: number;
  }> {
    const [product] = await this.db
      .select()
      .from(products)
      .where(eq(products.id, productId))
      .limit(1);
    if (!product || product.status !== 'published') {
      throw new ConflictException('Product must be published before notifying waitlist');
    }
    const variants = await this.db
      .select()
      .from(productVariants)
      .where(eq(productVariants.productId, productId));
    const sellable = variants.some((v) => v.priceKobo > 0 && v.stock > 0);
    if (!sellable) {
      throw new ConflictException(
        'Add prices and stock before notifying the waitlist',
      );
    }

    const storefront =
      this.config.get('STOREFRONT_URL', { infer: true }) ??
      this.config.get('CHECKOUT_CALLBACK_BASE_URL', { infer: true }) ??
      'http://localhost:3000';
    const productUrl = `${storefront.replace(/\/$/, '')}/products/${product.slug}`;

    const rows = await this.db
      .select()
      .from(productWaitlist)
      .where(
        and(eq(productWaitlist.productId, productId), isNull(productWaitlist.notifiedAt)),
      )
      .orderBy(asc(productWaitlist.createdAt));

    let sent = 0;
    let failed = 0;
    for (const row of rows) {
      try {
        await this.emails.sendTemplate('product_drop', row.email, {
          customer_name: row.name,
          product_name: product.name,
          product_url: productUrl,
        });
        await this.db
          .update(productWaitlist)
          .set({
            notifiedAt: new Date(),
            notifyStatus: 'sent',
            notifyError: null,
          })
          .where(eq(productWaitlist.id, row.id));
        sent += 1;
      } catch (err) {
        failed += 1;
        await this.db
          .update(productWaitlist)
          .set({
            notifyStatus: 'failed',
            notifyError: err instanceof Error ? err.message : 'Send failed',
          })
          .where(eq(productWaitlist.id, row.id));
      }
    }

    return { attempted: rows.length, sent, failed };
  }
}