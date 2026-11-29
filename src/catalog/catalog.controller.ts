import { Controller, Get, Param, Query } from '@nestjs/common';
import { Public } from '@nestjs/authentication';
import { ApiOperation, ApiParam, ApiQuery, ApiSecurity, ApiTags } from '@nestjs/swagger';
import { CatalogService } from './catalog.service.js';

@ApiTags('catalog')
@Public()
@ApiSecurity({})
@Controller()
export class CatalogController {
  constructor(private readonly catalog: CatalogService) {}

  @Get('home')
  @ApiOperation({ summary: 'Homepage payload (hero, new, featured, trust)' })
  getHome() {
    return this.catalog.getHome();
  }

  @Get('collections')
  @ApiOperation({ summary: 'List product collections' })
  listCollections() {
    return this.catalog.listCollections();
  }

  @Get('products')
  @ApiOperation({ summary: 'List products with filters' })
  @ApiQuery({ name: 'texture', required: false })
  @ApiQuery({ name: 'colour', required: false })
  @ApiQuery({ name: 'lace', required: false })
  @ApiQuery({ name: 'collection', required: false })
  @ApiQuery({ name: 'sort', required: false, enum: ['newest', 'price_asc', 'price_desc'] })
  @ApiQuery({ name: 'availability', required: false, enum: ['published', 'coming_soon'] })
  listProducts(
    @Query('texture') texture?: string,
    @Query('colour') colour?: string,
    @Query('lace') laceType?: string,
    @Query('collection') collection?: string,
    @Query('sort') sort?: 'newest' | 'price_asc' | 'price_desc',
    @Query('availability') availability?: string,
  ) {
    return this.catalog.listProducts({
      texture,
      colour,
      laceType,
      collection,
      sort: sort ?? 'newest',
      availability,
    });
  }

  @Get('products/:slug')
  @ApiOperation({ summary: 'Product detail by slug' })
  @ApiParam({ name: 'slug', type: String })
  getProduct(@Param('slug') slug: string) {
    return this.catalog.getProductBySlug(slug);
  }
}