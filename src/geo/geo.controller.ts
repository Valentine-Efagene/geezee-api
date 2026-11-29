import { Controller, Get, Param } from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Public } from '@nestjs/authentication';
import { GeoPlacesService } from './geo-places.service.js';

@ApiTags('geo')
@Public()
@Controller('geo')
export class GeoController {
  constructor(private readonly geo: GeoPlacesService) {}

  @Get(':countryCode/states')
  @ApiOperation({ summary: 'List states for a country (public)' })
  async listStates(@Param('countryCode') countryCode: string) {
    const items = await this.geo.listStates(countryCode);
    return {
      countryCode: countryCode.trim().toUpperCase(),
      items,
    };
  }

  @Get(':countryCode/:stateCode/cities')
  @ApiOperation({
    summary:
      'List cities/areas in a state (curated DB for Nigeria, GeoNames fallback)',
  })
  async listCities(
    @Param('countryCode') countryCode: string,
    @Param('stateCode') stateCode: string,
  ) {
    const code = countryCode.trim().toUpperCase();
    const subdivision = await this.geo.assertValidSubdivision(code, stateCode);
    const items = await this.geo.listCities(code, subdivision.code);
    return {
      countryCode: code,
      stateCode: subdivision.code,
      items,
    };
  }
}