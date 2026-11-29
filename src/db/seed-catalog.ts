import { config } from 'dotenv';
import { resolve } from 'node:path';
import { randomUUID } from 'node:crypto';
import { createDrizzleDb } from './create-drizzle.js';
import * as schema from './schema.js';

config({ path: resolve(process.cwd(), '.env.local') });
config({ path: resolve(process.cwd(), '.env') });

// Placeholder image URLs should match the storefront’s `placeholder-media` module (HTTP contract only).
const PLACEHOLDER_IMAGES = [
  'https://images.unsplash.com/photo-1560066984-138dadb4c035?auto=format&fit=crop&w=900&q=80',
  'https://images.unsplash.com/photo-1522337360788-8b13dee7a37e?auto=format&fit=crop&w=900&q=80',
  'https://images.unsplash.com/photo-1519699047748-de8e457a634e?auto=format&fit=crop&w=900&q=80',
  'https://images.unsplash.com/photo-1556228720-195a672e8a03?auto=format&fit=crop&w=900&q=80',
  'https://images.unsplash.com/photo-1560066984-138dadb4c035?auto=format&fit=crop&w=900&q=80',
];

const CATALOG = [
  {
    slug: 'glam-wave-lob',
    name: 'Glam Wave — Lob Edit',
    texture: 'wavy' as const,
    colour: '1B natural black',
    lace: '13x6' as const,
    isNew: true,
    featured: 1,
    description:
      'Soft glam waves on a shoulder-grazing lob. Pre-plucked HD lace, ready for everyday slay.',
    variants: [
      { label: 'Lob', length: '14"', density: '180%', price: 185_000_00, stock: 4 },
      { label: 'Mid', length: '16"', density: '200%', price: 210_000_00, stock: 3 },
    ],
  },
  {
    slug: 'riviera-hollywood',
    name: 'Riviera — Hollywood Edit',
    texture: 'straight' as const,
    colour: 'Mocha brown',
    lace: '13x4' as const,
    isNew: true,
    featured: 2,
    description: 'Silky straight units with a clean middle part. Red-carpet length options.',
    variants: [
      { label: 'Shoulder', length: '18"', density: '180%', price: 245_000_00, stock: 2 },
      { label: 'Mid chest', length: '22"', density: '200%', price: 320_000_00, stock: 2 },
    ],
  },
  {
    slug: 'raw-sea-wavy',
    name: 'Raw SEA wavy',
    texture: 'wavy' as const,
    colour: 'Natural black',
    lace: '13x6' as const,
    isNew: true,
    featured: 3,
    description: 'Undressed raw texture with sea-inspired movement. 13x6 HD lace frontal.',
    variants: [
      { label: 'Standard', length: '20"', density: '180%', price: 275_000_00, stock: 5 },
    ],
  },
  {
    slug: 'blonde-brown-highlights',
    name: 'Blonde × brown highlights',
    texture: 'wavy' as const,
    colour: 'Highlighted blonde',
    lace: '5x5' as const,
    isNew: false,
    featured: null,
    description: 'Dimensional colour melt on a loose wave pattern. Glueless 5x5 closure.',
    variants: [
      { label: 'Closure unit', length: '18"', density: '200%', price: 198_000_00, stock: 6 },
    ],
  },
  {
    slug: 'raw-indian-curly',
    name: '13×6 HD lace raw Indian curly',
    texture: 'curly' as const,
    colour: '2 toned brown',
    lace: '13x6' as const,
    isNew: true,
    featured: 4,
    description: 'Bouncy curls with full lace coverage. Best for volume lovers.',
    variants: [
      { label: 'Volume', length: '16"', density: '250%', price: 290_000_00, stock: 3 },
      { label: 'Extra length', length: '20"', density: '250%', price: 350_000_00, stock: 1 },
    ],
  },
  {
    slug: 'everyday-straight-bob',
    name: 'Everyday straight bob',
    texture: 'straight' as const,
    colour: 'Jet black',
    lace: '4x4' as const,
    isNew: false,
    featured: 5,
    description: 'Sharp bob cut, beginner-friendly install.',
    variants: [
      { label: '12" bob', length: '12"', density: '160%', price: 145_000_00, stock: 8 },
    ],
  },
];

async function main() {
  const db = createDrizzleDb();
  const [existing] = await db.select().from(schema.products).limit(1);
  if (existing) {
    console.info('Catalog already seeded; skipping.');
    return;
  }

  const classicId = randomUUID();
  const eliteId = randomUUID();
  await db.insert(schema.collections).values([
    {
      id: classicId,
      slug: 'classic',
      name: 'Classic',
      description: 'Everyday elevation — natural textures and ready lengths.',
      sortOrder: 0,
    },
    {
      id: eliteId,
      slug: 'elite',
      name: 'Elite',
      description: 'Premium finishes and statement drops.',
      sortOrder: 1,
    },
  ]);

  let imageIdx = 0;
  for (const item of CATALOG) {
    const productId = randomUUID();
    await db.insert(schema.products).values({
      id: productId,
      slug: item.slug,
      name: item.name,
      description: item.description,
      careGuide:
        'Store on a wig stand. Wash with sulfate-free shampoo. Air dry; low heat only.',
      deliveryInfo:
        'Lagos 2–3 business days. Other states 3–7 business days after payment confirms.',
      texture: item.texture,
      colour: item.colour,
      laceType: item.lace,
      isNewSeason: item.isNew,
      isPublished: true,
      featuredSortOrder: item.featured,
    });

    const minPrice = Math.min(...item.variants.map((v) => v.price));
    const collectionId = minPrice < 220_000_00 ? classicId : eliteId;
    await db.insert(schema.productCollections).values({
      productId,
      collectionId,
    });

    await db.insert(schema.productMedia).values({
      id: randomUUID(),
      productId,
      url: PLACEHOLDER_IMAGES[imageIdx % PLACEHOLDER_IMAGES.length],
      alt: item.name,
      kind: 'image',
      sortOrder: 0,
    });
    imageIdx += 1;

    for (const [index, v] of item.variants.entries()) {
      await db.insert(schema.productVariants).values({
        id: randomUUID(),
        productId,
        sku: `${item.slug}-${index + 1}`,
        label: v.label,
        length: v.length,
        density: v.density,
        priceKobo: v.price,
        stock: v.stock,
        isDefault: index === 0,
      });
    }
  }

  console.info(`Seeded ${CATALOG.length} products.`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});