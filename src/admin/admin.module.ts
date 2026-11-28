import { Module } from '@nestjs/common';
import { CatalogAdminPolicy } from '../authorization/catalog-admin.policy.js';
import { MediaAdminPolicy } from '../authorization/media-admin.policy.js';
import { AdminCatalogController } from './catalog/admin-catalog.controller.js';
import { AdminCatalogService } from './catalog/admin-catalog.service.js';
import { AdminMediaController } from './media/admin-media.controller.js';
import { AdminMediaService } from './media/admin-media.service.js';
import { AdminTemplatesController } from './templates/admin-templates.controller.js';
import { AdminTemplatesService } from './templates/admin-templates.service.js';
import { TemplatesBootstrapService } from './templates/templates-bootstrap.service.js';

@Module({
  controllers: [
    AdminCatalogController,
    AdminMediaController,
    AdminTemplatesController,
  ],
  providers: [
    AdminCatalogService,
    AdminMediaService,
    AdminTemplatesService,
    TemplatesBootstrapService,
    CatalogAdminPolicy,
    MediaAdminPolicy,
  ],
  exports: [AdminTemplatesService],
})
export class AdminModule {}