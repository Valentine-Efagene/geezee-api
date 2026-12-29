import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

const infraDir = join(__dirname, '..');

/** Gitignored `infra/aws/.env.secrets` for Paystack keys at `cdk deploy`. */
export function loadEnvSecretsFile(): void {
  const path = join(infraDir, '.env.secrets');
  if (!existsSync(path)) {
    return;
  }
  for (const line of readFileSync(path, 'utf8').split('\n')) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq <= 0) continue;
    const key = trimmed.slice(0, eq).trim();
    let value = trimmed.slice(eq + 1).trim();
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.slice(1, -1);
    }
    if (!process.env[key]) {
      process.env[key] = value;
    }
  }
}

export function paystackKeysFromEnv(): {
  secretKey?: string;
  webhookSigningSecret?: string;
} {
  const secretKey = process.env.PAYSTACK_SECRET_KEY?.trim();
  const webhookSigningSecret =
    process.env.PAYSTACK_WEBHOOK_SIGNING_SECRET?.trim() ||
    process.env.PAYSTACK_WEBHOOK_SECRET?.trim();
  return {
    secretKey: secretKey || undefined,
    webhookSigningSecret: webhookSigningSecret || undefined,
  };
}