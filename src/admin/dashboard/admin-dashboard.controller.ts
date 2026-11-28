import { Controller, Get } from '@nestjs/common';
import { Can } from '@nestjs/authorization';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { CatalogAdminPolicy } from '../../authorization/catalog-admin.policy.js';
import { AdminDashboardService } from './admin-dashboard.service.js';

@ApiTags('admin')
@ApiBearerAuth('access-token')
@Controller('admin')
export class AdminDashboardController {
  constructor(private readonly dashboard: AdminDashboardService) {}

  @Get('dashboard')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Admin overview metrics and recent activity' })
  getDashboard() {
    return this.dashboard.snapshot();
  }
}