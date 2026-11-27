import { Module } from '@nestjs/common';
import { GeoModule } from '../geo/geo.module.js';
import { LocationService } from './location.service.js';

@Module({
  imports: [GeoModule],
  providers: [LocationService],
  exports: [LocationService],
})
export class LocationModule {}