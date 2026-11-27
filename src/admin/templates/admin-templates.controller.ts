import { Body, Controller, Get, Param, Patch, Post } from '@nestjs/common';
import { Can } from '@nestjs/authorization';
import {
  ApiBearerAuth,
  ApiOperation,
  ApiParam,
  ApiTags,
} from '@nestjs/swagger';
import { CatalogAdminPolicy } from '../../authorization/catalog-admin.policy.js';
import {
  patchDocumentTemplateSchema,
  patchEmailTemplateSchema,
  previewVariablesSchema,
  type PatchDocumentTemplateDto,
  type PatchEmailTemplateDto,
  type PreviewVariablesDto,
} from './admin-templates.schemas.js';
import { AdminTemplatesService } from './admin-templates.service.js';

@ApiTags('admin')
@ApiBearerAuth('access-token')
@Controller('admin')
export class AdminTemplatesController {
  constructor(private readonly templates: AdminTemplatesService) {}

  @Get('email-templates')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'List email templates' })
  listEmail() {
    return this.templates.listEmailTemplates();
  }

  @Get('email-templates/:code')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Get email template' })
  @ApiParam({ name: 'code' })
  getEmail(@Param('code') code: string) {
    return this.templates.getEmailTemplate(code);
  }

  @Patch('email-templates/:code')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Update email template content' })
  patchEmail(
    @Param('code') code: string,
    @Body({ schema: patchEmailTemplateSchema }) body: PatchEmailTemplateDto,
  ) {
    return this.templates.patchEmailTemplate(code, body);
  }

  @Post('email-templates/:code/preview')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Preview rendered email' })
  previewEmail(
    @Param('code') code: string,
    @Body({ schema: previewVariablesSchema }) body: PreviewVariablesDto,
  ) {
    return this.templates.previewEmailTemplate(code, body.variables);
  }

  @Get('document-templates')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'List document templates' })
  listDocuments() {
    return this.templates.listDocumentTemplates();
  }

  @Get('document-templates/:code')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Get document template' })
  getDocument(@Param('code') code: string) {
    return this.templates.getDocumentTemplate(code);
  }

  @Patch('document-templates/:code')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Update document template' })
  patchDocument(
    @Param('code') code: string,
    @Body({ schema: patchDocumentTemplateSchema }) body: PatchDocumentTemplateDto,
  ) {
    return this.templates.patchDocumentTemplate(code, body);
  }

  @Post('document-templates/:code/preview')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Preview rendered document HTML' })
  previewDocument(
    @Param('code') code: string,
    @Body({ schema: previewVariablesSchema }) body: PreviewVariablesDto,
  ) {
    return this.templates.previewDocumentTemplate(code, body.variables);
  }
}