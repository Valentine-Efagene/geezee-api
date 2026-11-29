/** Substituted raw into HTML (URLs and pre-rendered fragments). */
const HTML_RAW_PLACEHOLDER_KEYS = new Set([
  'contentHtml',
  'contentText',
  'logoUrl',
  'storeUrl',
  'dashboardLink',
  'orderItemsHtml',
]);

function escapeHtml(s: string): string {
  return s
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

export function applyTemplatePlaceholders(
  template: string,
  variables: Record<string, string>,
  htmlMode: boolean,
): string {
  return template.replace(/\{\{(\w+)\}\}/g, (_match, key: string) => {
    const value = variables[key] ?? '';
    if (htmlMode && !HTML_RAW_PLACEHOLDER_KEYS.has(key)) {
      return escapeHtml(value);
    }
    return value;
  });
}

export type RenderedEmail = {
  subject: string;
  text: string;
  html: string;
};

export type EmailTemplateBodies = {
  subject: string;
  textBody: string;
  htmlBody: string;
};

import {
  resolveEmailLogoUrl,
  resolveStoreFrontUrl,
} from '../config/store-front-url.js';

export function buildBrandVariables(appBaseUrl: string): Record<string, string> {
  const storeUrl = resolveStoreFrontUrl([
    process.env.STORE_FRONT_URL?.trim() || appBaseUrl,
  ]);
  const logoUrl = resolveEmailLogoUrl(storeUrl);

  return {
    brandName: 'Geezee',
    brandTagline: 'Premium hair, made simple',
    storeUrl,
    logoUrl,
    supportEmail: process.env.SUPPORT_EMAIL ?? 'hello@geezee.shop',
  };
}

export function composeTemplatedEmail(
  message: EmailTemplateBodies,
  layout: Pick<EmailTemplateBodies, 'textBody' | 'htmlBody'>,
  variables: Record<string, string>,
  appBaseUrl: string,
): RenderedEmail {
  const brand = buildBrandVariables(appBaseUrl);
  const merged = { ...brand, ...variables };

  const contentHtml = applyTemplatePlaceholders(message.htmlBody, merged, true);
  const contentText = applyTemplatePlaceholders(message.textBody, merged, false);

  const withContent = {
    ...merged,
    contentHtml,
    contentText,
  };

  return {
    subject: applyTemplatePlaceholders(message.subject, merged, false),
    text: applyTemplatePlaceholders(layout.textBody, withContent, false),
    html: applyTemplatePlaceholders(layout.htmlBody, withContent, true),
  };
}

export function renderLayoutPreview(
  layout: Pick<EmailTemplateBodies, 'textBody' | 'htmlBody'>,
  variables: Record<string, string>,
  appBaseUrl: string,
): Pick<RenderedEmail, 'text' | 'html'> {
  const brand = buildBrandVariables(appBaseUrl);
  const merged = { ...brand, ...variables };
  return {
    text: applyTemplatePlaceholders(layout.textBody, merged, false),
    html: applyTemplatePlaceholders(layout.htmlBody, merged, true),
  };
}

export function renderDocumentHtml(
  htmlTemplate: string,
  cssStyles: string | null | undefined,
  variables: Record<string, string>,
): string {
  const body = applyTemplatePlaceholders(htmlTemplate, variables, true);
  const css = cssStyles?.trim() ?? '';
  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<style>
${css}
</style>
</head>
<body>
${body}
</body>
</html>`;
}