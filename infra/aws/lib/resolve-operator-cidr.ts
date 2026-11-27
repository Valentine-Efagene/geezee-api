import { execSync } from 'node:child_process';

const CHECKIP_URL = 'https://checkip.amazonaws.com';

function normalizeCidr(value: string): string {
  const trimmed = value.trim();
  if (!trimmed) return trimmed;
  return trimmed.includes('/') ? trimmed : `${trimmed}/32`;
}

/**
 * Dev-only Postgres operator CIDR for DBeaver / drizzle-kit.
 * Resolved on the machine running `cdk deploy` (not in AWS — a Custom Resource would use Lambda egress).
 */
export function resolveOperatorCidr(
  stage: string,
  contextValue: unknown,
): string | undefined {
  if (stage === 'prod') return undefined;
  if (process.env.CDK_SKIP_OPERATOR_IP === 'true') return undefined;

  const fromContext =
    typeof contextValue === 'string' ? contextValue.trim() : '';
  const fromEnv = process.env.MIGRATE_ALLOW_CIDR?.trim() ?? '';
  const explicit = fromContext || fromEnv;

  if (explicit === 'false' || explicit === 'off') return undefined;
  if (explicit) return normalizeCidr(explicit);

  if (process.env.CI === 'true') {
    // eslint-disable-next-line no-console
    console.warn(
      '[geezee-cdk] CI: set MIGRATE_ALLOW_CIDR or CDK_SKIP_OPERATOR_IP=true to skip operator IP lookup',
    );
    return undefined;
  }

  try {
    const ip = execSync(`curl -sf --max-time 8 ${CHECKIP_URL}`, {
      encoding: 'utf8',
    }).trim();
    if (!/^\d{1,3}(\.\d{1,3}){3}$/.test(ip)) {
      throw new Error(`unexpected checkip response: ${ip}`);
    }
    const cidr = normalizeCidr(ip);
    // eslint-disable-next-line no-console
    console.warn(`[geezee-cdk] dev operator CIDR: ${cidr} (from ${CHECKIP_URL})`);
    return cidr;
  } catch {
    // eslint-disable-next-line no-console
    console.warn(
      `[geezee-cdk] could not resolve public IP; dev cluster stays private (override with -c migrateAllowCidr=…/32)`,
    );
    return undefined;
  }
}