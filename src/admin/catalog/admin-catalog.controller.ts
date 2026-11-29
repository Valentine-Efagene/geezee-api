import {
  Body,
  Controller,
  Delete,
  Get,
  Param,
  Patch,
  Post,
  Put,
} from '@nestjs/common';
import { CurrentUser } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiParam,
  ApiTags,
} from '@nestjs/swagger';
import { CatalogAdminPolicy } from '../../authorization/catalog-admin.policy.js';
import type { SessionUser } from '../../auth/session-user.js';
import {
  addMediaSchema,
  createProductSchema,
  createVariantSchema,
  patchMediaSchema,
  patchVariantSchema,
  reorderMediaSchema,
  setCollectionsSchema,
  updateProductSchema,
  type AddMediaDto,
  type CreateProductDto,
  type PatchMediaDto,
  type PatchVariantDto,
  type ReorderMediaDto,
  type SetCollectionsDto,
  type UpdateProductDto,
} from './admin-catalog.schemas.js';
import { AdminCatalogService } from './admin-catalog.service.js';
type CreateVariantDto = NonNullable<CreateProductDto['variants']>[number];

@ApiTags('admin')
@ApiBearerAuth('access-token')
@Controller('admin')
export class AdminCatalogController {
  constructor(private readonly catalog: AdminCatalogService) {}

  @Get('products')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'List all products (includes unpublished)' })
  listProducts(@CurrentUser() _user: SessionUser) {
    return this.catalog.listProducts();
  }

  @Get('products/:id')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Product detail by id' })
  @ApiParam({ name: 'id', type: String })
  getProduct(@Param('id') id: string, @CurrentUser() _user: SessionUser) {
    return this.catalog.getProduct(id);
  }

  @Post('products')
  @Can(CatalogAdminPolicy, 'create')
  @ApiOperation({ summary: 'Create product' })
  createProduct(
    @Body({ schema: createProductSchema }) body: CreateProductDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.createProduct(body);
  }

  @Patch('products/:id')
  @Can(CatalogAdminPolicy, 'update')
  @ApiOperation({ summary: 'Update product' })
  updateProduct(
    @Param('id') id: string,
    @Body({ schema: updateProductSchema }) body: UpdateProductDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.updateProduct(id, body);
  }

  @Delete('products/:id')
  @Can(CatalogAdminPolicy, 'delete')
  @ApiOperation({ summary: 'Delete product' })
  deleteProduct(@Param('id') id: string, @CurrentUser() _user: SessionUser) {
    return this.catalog.deleteProduct(id);
  }

  @Post('products/:id/variants')
  @Can(CatalogAdminPolicy, 'update')
  addVariant(
    @Param('id') id: string,
    @Body({ schema: createVariantSchema }) body: CreateVariantDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.addVariant(id, body);
  }

  @Patch('products/:id/variants/:variantId')
  @Can(CatalogAdminPolicy, 'update')
  patchVariant(
    @Param('id') id: string,
    @Param('variantId') variantId: string,
    @Body({ schema: patchVariantSchema }) body: PatchVariantDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.patchVariant(id, variantId, body);
  }

  @Delete('products/:id/variants/:variantId')
  @Can(CatalogAdminPolicy, 'update')
  deleteVariant(
    @Param('id') id: string,
    @Param('variantId') variantId: string,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.deleteVariant(id, variantId);
  }

  @Post('products/:id/media')
  @Can(CatalogAdminPolicy, 'update')
  addMedia(
    @Param('id') id: string,
    @Body({ schema: addMediaSchema }) body: AddMediaDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.addMedia(id, body);
  }

  @Delete('products/:id/media/:mediaId')
  @Can(CatalogAdminPolicy, 'update')
  deleteMedia(
    @Param('id') id: string,
    @Param('mediaId') mediaId: string,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.deleteMedia(id, mediaId);
  }

  @Patch('products/:id/media/:mediaId')
  @Can(CatalogAdminPolicy, 'update')
  patchMedia(
    @Param('id') id: string,
    @Param('mediaId') mediaId: string,
    @Body({ schema: patchMediaSchema }) body: PatchMediaDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.patchMedia(id, mediaId, body);
  }

  @Put('products/:id/media/order')
  @Can(CatalogAdminPolicy, 'update')
  reorderMedia(
    @Param('id') id: string,
    @Body({ schema: reorderMediaSchema }) body: ReorderMediaDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.reorderMedia(id, body);
  }

  @Get('collections')
  @Can(CatalogAdminPolicy, 'manage')
  listCollections(@CurrentUser() _user: SessionUser) {
    return this.catalog.listCollections();
  }

  @Post('products/:id/collections')
  @Can(CatalogAdminPolicy, 'update')
  setCollections(
    @Param('id') id: string,
    @Body({ schema: setCollectionsSchema }) body: SetCollectionsDto,
    @CurrentUser() _user: SessionUser,
  ) {
    return this.catalog.replaceCollections(id, body);
  }
}