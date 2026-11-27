import { Module } from '@nestjs/common';
import { SettingsModule } from '../settings/settings.module.js';
import { GeoBootstrapService } from './geo-bootstrap.service.js';
import { GeoController } from './geo.controller.js';
import { GeoNamesClientService } from './geonames-client.service.js';
import { GeoPlacesService } from './geo-places.service.js';

@Module({
  imports: [SettingsModule],
  controllers: [GeoController],
  providers: [GeoPlacesService, GeoNamesClientService, GeoBootstrapService],
  exports: [GeoPlacesService],
})
export class GeoModule {}