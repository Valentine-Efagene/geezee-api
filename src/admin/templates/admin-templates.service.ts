import {
  BadRequestException,
  Inject,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { ConfigService } from '@nestjs/config';
import type { Env } from '../../config/env.schema.js';
import { DRIZZLE, type DrizzleDb } from '../../db/db.module.js';
import { PgEnum, pgEnumCast } from '../../db/pg-enum.js';
import {
  documentTemplates,
  emailTemplates,
  type DocumentTemplate,
  type EmailTemplate,
} from '../../db/schema.js';
import {
  DEFAULT_DOCUMENT_TEMPLATES,
  DEFAULT_EMAIL_TEMPLATES,
  EMAIL_LAYOUT_CODE,
} from '../../templates/template-defaults.js';
import {
  composeTemplatedEmail,
  renderDocumentHtml,
  renderLayoutPreview,
  type RenderedEmail,
} from '../../templates/template-render.js';
import type {
  PatchDocumentTemplateDto,
  PatchEmailTemplateDto,
} from './admin-templates.schemas.js';

function toEmailDto(row: EmailTemplate) {
  return {
    code: row.code,
    name: row.name,
    description: row.description,
    kind: row.kind,
    layoutCode: row.layoutCode,
    subject: row.subject,
    textBody: row.textBody,
    htmlBody: row.htmlBody,
    sampleVariables: row.sampleVariables ?? {},
    isSystem: row.isSystem,
    updatedAt: row.updatedAt.toISOString(),
  };
}

function toDocumentDto(row: DocumentTemplate) {
  return {
    code: row.code,
    name: row.name,
    description: row.description,
    htmlTemplate: row.htmlTemplate,
    cssStyles: row.cssStyles,
    sampleVariables: row.sampleVariables ?? {},
    isSystem: row.isSystem,
    updatedAt: row.updatedAt.toISOString(),
  };
}

@Injectable()
export class AdminTemplatesService {
  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly config: ConfigService<Env, true>,
  ) {}

  private appBaseUrl(): string {
    const origins = this.config.get('CORS_ORIGINS', { infer: true });
    return origins[0] ?? 'http://localhost:3000';
  }

  async listEmailTemplates() {
    const rows = await this.db.select().from(emailTemplates);
    return rows
      .map((r) => ({
        code: r.code,
        name: r.name,
        description: r.description,
        kind: r.kind,
      }))
      .sort((a, b) => a.name.localeCompare(b.name));
  }

  async getEmailTemplate(code: string) {
    const row = await this.requireEmailRow(code);
    return toEmailDto(row);
  }

  async patchEmailTemplate(code: string, dto: PatchEmailTemplateDto) {
    await this.requireEmailRow(code);
    if (Object.keys(dto).length === 0) {
      throw new BadRequestException('No fields to update');
    }
    const [updated] = await this.db
      .update(emailTemplates)
      .set({
        ...dto,
        updatedAt: new Date(),
      })
      .where(eq(emailTemplates.code, code))
      .returning();
    if (!updated) throw new NotFoundException('Template not found');
    return toEmailDto(updated);
  }

  async previewEmailTemplate(
    code: string,
    variables?: Record<string, string>,
  ): Promise<RenderedEmail | Pick<RenderedEmail, 'html' | 'text'>> {
    const row = await this.requireEmailRow(code);
    const vars = { ...row.sampleVariables, ...variables };

    if (row.kind === 'layout') {
      return renderLayoutPreview(row, vars, this.appBaseUrl());
    }

    const layoutCode = row.layoutCode ?? EMAIL_LAYOUT_CODE;
    const [layout] = await this.db
      .select()
      .from(emailTemplates)
      .where(eq(emailTemplates.code, layoutCode))
      .limit(1);
    if (!layout || layout.kind !== 'layout') {
      throw new BadRequestException(`Layout "${layoutCode}" not found`);
    }

    return composeTemplatedEmail(row, layout, vars, this.appBaseUrl());
  }

  async listDocumentTemplates() {
    const rows = await this.db.select().from(documentTemplates);
    return rows
      .map((r) => ({
        code: r.code,
        name: r.name,
        description: r.description,
      }))
      .sort((a, b) => a.name.localeCompare(b.name));
  }

  async getDocumentTemplate(code: string) {
    const row = await this.requireDocumentRow(code);
    return toDocumentDto(row);
  }

  async patchDocumentTemplate(code: string, dto: PatchDocumentTemplateDto) {
    await this.requireDocumentRow(code);
    if (Object.keys(dto).length === 0) {
      throw new BadRequestException('No fields to update');
    }
    const [updated] = await this.db
      .update(documentTemplates)
      .set({
        ...dto,
        updatedAt: new Date(),
      })
      .where(eq(documentTemplates.code, code))
      .returning();
    if (!updated) throw new NotFoundException('Template not found');
    return toDocumentDto(updated);
  }

  async previewDocumentTemplate(
    code: string,
    variables?: Record<string, string>,
  ): Promise<{ html: string }> {
    const row = await this.requireDocumentRow(code);
    const brand = { brandName: 'Geezee' };
    const vars = { ...brand, ...row.sampleVariables, ...variables };
    return {
      html: renderDocumentHtml(row.htmlTemplate, row.cssStyles, vars),
    };
  }

  private async requireEmailRow(code: string): Promise<EmailTemplate> {
    const [row] = await this.db
      .select()
      .from(emailTemplates)
      .where(eq(emailTemplates.code, code))
      .limit(1);
    if (!row) throw new NotFoundException('Email template not found');
    return row;
  }

  private async requireDocumentRow(code: string): Promise<DocumentTemplate> {
    const [row] = await this.db
      .select()
      .from(documentTemplates)
      .where(eq(documentTemplates.code, code))
      .limit(1);
    if (!row) throw new NotFoundException('Document template not found');
    return row;
  }

  /** Idempotent seed (dev migrate / explicit script). */
  async seedDefaults(options?: { overwrite?: boolean }): Promise<void> {
    const overwrite = options?.overwrite ?? false;
    const now = new Date();

    for (const def of DEFAULT_EMAIL_TEMPLATES) {
      const [existing] = await this.db
        .select()
        .from(emailTemplates)
        .where(eq(emailTemplates.code, def.code))
        .limit(1);
      const syncLayout = def.kind === 'layout';
      if (existing && !overwrite && !syncLayout) continue;

      await this.db
        .insert(emailTemplates)
        .values({
          code: def.code,
          name: def.name,
          description: def.description,
          kind: pgEnumCast(PgEnum.emailTemplateKind, def.kind),
          layoutCode: def.layoutCode,
          subject: def.subject,
          textBody: def.textBody,
          htmlBody: def.htmlBody,
          sampleVariables: def.sampleVariables,
          isSystem: true,
          createdAt: now,
          updatedAt: now,
        })
        .onConflictDoUpdate({
          target: emailTemplates.code,
          set:
            overwrite || syncLayout
              ? {
                  name: def.name,
                  description: def.description,
                  kind: pgEnumCast(PgEnum.emailTemplateKind, def.kind),
                  layoutCode: def.layoutCode,
                  subject: def.subject,
                  textBody: def.textBody,
                  htmlBody: def.htmlBody,
                  sampleVariables: def.sampleVariables,
                  updatedAt: now,
                }
              : { updatedAt: now },
        });
    }

    for (const def of DEFAULT_DOCUMENT_TEMPLATES) {
      const [existing] = await this.db
        .select()
        .from(documentTemplates)
        .where(eq(documentTemplates.code, def.code))
        .limit(1);
      if (existing && !overwrite) continue;

      await this.db
        .insert(documentTemplates)
        .values({
          code: def.code,
          name: def.name,
          description: def.description,
          htmlTemplate: def.htmlTemplate,
          cssStyles: def.cssStyles,
          sampleVariables: def.sampleVariables,
          isSystem: true,
          createdAt: now,
          updatedAt: now,
        })
        .onConflictDoUpdate({
          target: documentTemplates.code,
          set: overwrite
            ? {
                name: def.name,
                description: def.description,
                htmlTemplate: def.htmlTemplate,
                cssStyles: def.cssStyles,
                sampleVariables: def.sampleVariables,
                updatedAt: now,
              }
            : { updatedAt: now },
        });
    }
  }
}