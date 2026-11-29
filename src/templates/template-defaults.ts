export const EMAIL_LAYOUT_CODE = 'layout_standard' as const;

export type DefaultEmailTemplate = {
  code: string;
  name: string;
  description: string;
  kind: 'layout' | 'message';
  layoutCode: string | null;
  subject: string;
  textBody: string;
  htmlBody: string;
  sampleVariables: Record<string, string>;
};

export type DefaultDocumentTemplate = {
  code: string;
  name: string;
  description: string;
  htmlTemplate: string;
  cssStyles: string;
  sampleVariables: Record<string, string>;
};

const SAMPLE = {
  greeting: 'Hello Jane,',
  code: '482910',
  expiryMinutes: '15',
  orderNumber: 'GZ-1042',
  orderDate: '27 Nov 2026',
  customerName: 'Jane Doe',
  customerEmail: 'jane@example.com',
  totalFormatted: '₦128,500.00',
  deliveryAddress: '12 Admiralty Way, Lekki, Lagos',
};

export const DEFAULT_EMAIL_TEMPLATES: DefaultEmailTemplate[] = [
  {
    code: EMAIL_LAYOUT_CODE,
    kind: 'layout',
    layoutCode: null,
    name: 'Standard layout',
    description: 'Shared wrapper with logo, message slot, and footer.',
    subject: '',
    textBody: [
      '{{brandName}} — {{brandTagline}}',
      '{{storeUrl}}',
      '',
      '{{contentText}}',
      '',
      '—',
      '{{brandName}} · {{supportEmail}}',
    ].join('\n'),
    htmlBody: `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
</head>
<body style="margin:0;padding:0;background:#faf8f5;font-family:system-ui,-apple-system,sans-serif;">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#faf8f5;padding:28px 12px;">
<tr><td align="center">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:560px;background:#ffffff;border-radius:8px;border:1px solid #e7e5e4;">
<tr><td style="padding:28px 32px 20px;text-align:center;border-bottom:1px solid #f5f5f4;">
<a href="{{storeUrl}}" style="text-decoration:none;color:#1c1917;">
<img src="{{logoUrl}}" alt="{{brandName}}" width="132" style="display:block;margin:0 auto;height:auto;max-width:200px;border:0;outline:none;" />
<span style="display:block;margin-top:10px;font-size:11px;letter-spacing:0.12em;text-transform:uppercase;color:#78716c;">{{brandTagline}}</span>
</a>
</td></tr>
<tr><td style="padding:28px 32px;color:#1c1917;font-size:15px;line-height:1.65;">
{{contentHtml}}
</td></tr>
<tr><td style="padding:20px 32px 28px;background:#fafaf9;border-top:1px solid #f5f5f4;font-size:12px;color:#78716c;text-align:center;">
<p style="margin:0;">Questions? <a href="mailto:{{supportEmail}}" style="color:#44403c;">{{supportEmail}}</a></p>
<p style="margin:8px 0 0;"><a href="{{storeUrl}}" style="color:#44403c;text-decoration:none;">{{storeUrl}}</a></p>
</td></tr>
</table>
</td></tr>
</table>
</body>
</html>`,
    sampleVariables: { ...SAMPLE },
  },
  {
    code: 'email_verification',
    kind: 'message',
    layoutCode: EMAIL_LAYOUT_CODE,
    name: 'Email verification',
    description: 'OTP sent after sign-up when confirmation is required.',
    subject: 'Your {{brandName}} verification code',
    textBody: [
      '{{greeting}}',
      '',
      'Use this code to confirm your email:',
      '',
      '{{code}}',
      '',
      'It expires in {{expiryMinutes}} minutes.',
    ].join('\n'),
    htmlBody: `<p style="margin:0 0 16px;">{{greeting}}</p>
<p style="margin:0 0 16px;">Use this code to confirm your email:</p>
<p style="margin:0 0 8px;font-size:28px;font-weight:600;letter-spacing:0.2em;">{{code}}</p>
<p style="margin:0;color:#78716c;font-size:14px;">Expires in {{expiryMinutes}} minutes.</p>`,
    sampleVariables: {
      greeting: SAMPLE.greeting,
      code: SAMPLE.code,
      expiryMinutes: SAMPLE.expiryMinutes,
    },
  },
  {
    code: 'password_reset',
    kind: 'message',
    layoutCode: EMAIL_LAYOUT_CODE,
    name: 'Password reset',
    description: 'OTP for forgot-password flow.',
    subject: 'Reset your {{brandName}} password',
    textBody: [
      '{{greeting}}',
      '',
      'Your password reset code:',
      '',
      '{{code}}',
      '',
      'It expires in {{expiryMinutes}} minutes. If you did not request this, ignore this email.',
    ].join('\n'),
    htmlBody: `<p style="margin:0 0 16px;">{{greeting}}</p>
<p style="margin:0 0 16px;">Your password reset code:</p>
<p style="margin:0 0 8px;font-size:28px;font-weight:600;letter-spacing:0.2em;">{{code}}</p>
<p style="margin:0;color:#78716c;font-size:14px;">Expires in {{expiryMinutes}} minutes.</p>`,
    sampleVariables: {
      greeting: SAMPLE.greeting,
      code: SAMPLE.code,
      expiryMinutes: SAMPLE.expiryMinutes,
    },
  },
  {
    code: 'product_drop',
    kind: 'message',
    layoutCode: EMAIL_LAYOUT_CODE,
    name: 'Product drop (waitlist)',
    description: 'Manual notify when a coming-soon product goes on sale.',
    subject: '{{product_name}} is here',
    textBody: [
      'Hi {{customer_name}},',
      '',
      '{{product_name}} is now available on {{brandName}}.',
      '',
      'Shop it here: {{product_url}}',
    ].join('\n'),
    htmlBody: `<p style="margin:0 0 16px;">Hi {{customer_name}},</p>
<p style="margin:0 0 16px;"><strong>{{product_name}}</strong> is now available.</p>
<p style="margin:0;"><a href="{{product_url}}" style="color:#1c1917;">Shop this piece</a></p>`,
    sampleVariables: {
      customer_name: SAMPLE.customerName,
      product_name: 'Raw SEA wavy',
      product_url: 'https://example.com/products/raw-sea-wavy',
    },
  },
  {
    code: 'order_confirmation',
    kind: 'message',
    layoutCode: EMAIL_LAYOUT_CODE,
    name: 'Order confirmation',
    description: 'Sent to the customer after a successful payment.',
    subject: 'Order {{orderNumber}} confirmed',
    textBody: [
      '{{greeting}}',
      '',
      'Thanks for your order {{orderNumber}} on {{orderDate}}.',
      'Total: {{totalFormatted}}',
      '',
      'Delivery:',
      '{{deliveryAddress}}',
    ].join('\n'),
    htmlBody: `<p style="margin:0 0 16px;">{{greeting}}</p>
<p style="margin:0 0 16px;">Thanks for your order <strong>{{orderNumber}}</strong> on {{orderDate}}.</p>
<p style="margin:0 0 8px;">Total: <strong>{{totalFormatted}}</strong></p>
<p style="margin:16px 0 4px;font-size:13px;font-weight:600;color:#78716c;">Delivery</p>
<p style="margin:0;">{{deliveryAddress}}</p>
{{orderItemsHtml}}`,
    sampleVariables: {
      greeting: SAMPLE.greeting,
      orderNumber: SAMPLE.orderNumber,
      orderDate: SAMPLE.orderDate,
      totalFormatted: SAMPLE.totalFormatted,
      deliveryAddress: SAMPLE.deliveryAddress,
      orderItemsHtml:
        '<table style="width:100%;margin-top:16px;font-size:14px;"><tr><td>Silk straight 22"</td><td align="right">₦128,500</td></tr></table>',
    },
  },
];

export const DEFAULT_DOCUMENT_TEMPLATES: DefaultDocumentTemplate[] = [
  {
    code: 'order_receipt',
    name: 'Order receipt',
    description: 'PDF-ready receipt for paid orders.',
    sampleVariables: {
      orderNumber: SAMPLE.orderNumber,
      orderDate: SAMPLE.orderDate,
      customerName: SAMPLE.customerName,
      customerEmail: SAMPLE.customerEmail,
      totalFormatted: SAMPLE.totalFormatted,
      deliveryAddress: SAMPLE.deliveryAddress,
      orderItemsHtml:
        '<tr><td>Silk straight 22" × 1</td><td class="num">₦128,500</td></tr>',
    },
    cssStyles: `
* { box-sizing: border-box; }
body { margin: 0; padding: 32px; font-family: system-ui, sans-serif; color: #1c1917; background: #fff; }
h1 { font-family: Georgia, serif; font-size: 24px; margin: 0 0 4px; }
.meta { font-size: 13px; color: #78716c; margin-bottom: 24px; }
.section { margin-top: 20px; }
.section h2 { font-size: 11px; text-transform: uppercase; letter-spacing: 0.12em; color: #78716c; margin: 0 0 8px; }
table.items { width: 100%; border-collapse: collapse; font-size: 14px; }
table.items td { padding: 8px 0; border-bottom: 1px solid #e7e5e4; }
table.items td.num { text-align: right; font-variant-numeric: tabular-nums; }
.total { margin-top: 16px; font-size: 16px; font-weight: 600; text-align: right; }
`,
    htmlTemplate: `<header>
<h1>{{brandName}}</h1>
<p class="meta">Receipt · Order {{orderNumber}} · {{orderDate}}</p>
</header>
<div class="section">
<h2>Customer</h2>
<p style="margin:0;">{{customerName}}<br />{{customerEmail}}</p>
</div>
<div class="section">
<h2>Items</h2>
<table class="items">
<tbody>
{{orderItemsHtml}}
</tbody>
</table>
<p class="total">Total {{totalFormatted}}</p>
</div>
<div class="section">
<h2>Delivery</h2>
<p style="margin:0;">{{deliveryAddress}}</p>
</div>`,
  },
];

export const EMAIL_TEMPLATE_CODES = DEFAULT_EMAIL_TEMPLATES.map((t) => t.code);
export const DOCUMENT_TEMPLATE_CODES = DEFAULT_DOCUMENT_TEMPLATES.map(
  (t) => t.code,
);