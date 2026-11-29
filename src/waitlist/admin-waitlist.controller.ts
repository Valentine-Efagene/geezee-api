import {
  Controller,
  Get,
  Header,
  Param,
  Post,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { CurrentUser } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import type { SessionUser } from '../auth/session-user.js';
import { CatalogAdminPolicy } from '../authorization/catalog-admin.policy.js';
import { WaitlistService } from './waitlist.service.js';

@ApiTags('admin')
@ApiBearerAuth('access-token')
@Controller('admin/products')
export class AdminWaitlistController {
  constructor(private readonly waitlist: WaitlistService) {}

  @Get(':id/waitlist')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'List waitlist signups for a product' })
  list(@CurrentUser() _user: SessionUser, @Param('id') productId: string) {
    return this.waitlist.listForProduct(productId);
  }

  @Get(':id/waitlist/export.csv')
  @Can(CatalogAdminPolicy, 'manage')
  @Header('Content-Type', 'text/csv; charset=utf-8')
  @Header('Content-Disposition', 'attachment; filename="waitlist.csv"')
  @ApiOperation({ summary: 'Export waitlist CSV' })
  async exportCsv(@CurrentUser() _user: SessionUser, @Param('id') productId: string) {
    const rows = await this.waitlist.listForProduct(productId);
    const header = 'name,email,phone,preferred_length,created_at,notified_at';
    const lines = rows.map((r) =>
      [
        csv(r.name),
        csv(r.email),
        csv(r.phone ?? ''),
        csv(r.preferredLength ?? ''),
        csv(r.createdAt.toISOString()),
        csv(r.notifiedAt?.toISOString() ?? ''),
      ].join(','),
    );
    return [header, ...lines].join('\n');
  }

  @Post(':id/waitlist/notify')
  @Can(CatalogAdminPolicy, 'update')
  @ApiOperation({ summary: 'Notify waitlist (manual, idempotent per signup)' })
  notify(@CurrentUser() _user: SessionUser, @Param('id') productId: string) {
    return this.waitlist.notifyWaitlist(productId);
  }
}

function csv(value: string): string {
  if (/[",\n]/.test(value)) {
    return `"${value.replace(/"/g, '""')}"`;
  }
  return value;
}