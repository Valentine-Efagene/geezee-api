import { describe, expect, it } from 'vitest';
import { applyTemplatePlaceholders, composeTemplatedEmail } from './template-render.js';
import {
  DEFAULT_EMAIL_TEMPLATES,
  EMAIL_LAYOUT_CODE,
} from './template-defaults.js';

describe('template-render', () => {
  it('escapes html in message mode', () => {
    const out = applyTemplatePlaceholders(
      'Hello {{name}}',
      { name: '<script>' },
      true,
    );
    expect(out).not.toContain('<script>');
  });

  it('composes layout + verification message', () => {
    const layout = DEFAULT_EMAIL_TEMPLATES.find((t) => t.code === EMAIL_LAYOUT_CODE)!;
    const message = DEFAULT_EMAIL_TEMPLATES.find(
      (t) => t.code === 'email_verification',
    )!;
    const rendered = composeTemplatedEmail(
      message,
      layout,
      { code: '123456', greeting: 'Hi,' },
      'http://localhost:3000',
    );
    expect(rendered.subject).toContain('Geezee');
    expect(rendered.html).toContain('123456');
    expect(rendered.html).toContain('http://localhost:3000/logo.png');
    expect(rendered.html).toContain('Premium hair, made simple');
  });
});