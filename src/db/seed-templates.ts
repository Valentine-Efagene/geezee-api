import { createDrizzleDb } from './create-drizzle.js';
import { PgEnum, pgEnumCast } from './pg-enum.js';
import {
  DEFAULT_DOCUMENT_TEMPLATES,
  DEFAULT_EMAIL_TEMPLATES,
} from '../templates/template-defaults.js';
import { documentTemplates, emailTemplates } from './schema.js';
import { eq } from 'drizzle-orm';

const overwrite = process.argv.includes('--force');

async function main() {
  const db = createDrizzleDb();
  const now = new Date();

  for (const def of DEFAULT_EMAIL_TEMPLATES) {
    if (!overwrite) {
      const [existing] = await db
        .select({ code: emailTemplates.code })
        .from(emailTemplates)
        .where(eq(emailTemplates.code, def.code))
        .limit(1);
      if (existing) {
        console.log(`skip email template ${def.code}`);
        continue;
      }
    }
    await db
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
        set: {
          name: def.name,
          description: def.description,
          kind: pgEnumCast(PgEnum.emailTemplateKind, def.kind),
          layoutCode: def.layoutCode,
          subject: def.subject,
          textBody: def.textBody,
          htmlBody: def.htmlBody,
          sampleVariables: def.sampleVariables,
          updatedAt: now,
        },
      });
    console.log(`seeded email template ${def.code}`);
  }

  for (const def of DEFAULT_DOCUMENT_TEMPLATES) {
    if (!overwrite) {
      const [existing] = await db
        .select({ code: documentTemplates.code })
        .from(documentTemplates)
        .where(eq(documentTemplates.code, def.code))
        .limit(1);
      if (existing) {
        console.log(`skip document template ${def.code}`);
        continue;
      }
    }
    await db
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
        set: {
          name: def.name,
          description: def.description,
          htmlTemplate: def.htmlTemplate,
          cssStyles: def.cssStyles,
          sampleVariables: def.sampleVariables,
          updatedAt: now,
        },
      });
    console.log(`seeded document template ${def.code}`);
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});