import { GetSecretValueCommand, SecretsManagerClient } from '@aws-sdk/client-secrets-manager';

/**
 * Resolves a Postgres URL from Secrets Manager.
 * Accepts plaintext URL, JSON `{ url }`, or legacy RDS JSON credentials.
 */
export async function databaseUrlFromSecret(
  secretArn: string,
  region = process.env.AWS_REGION ?? 'us-east-1',
): Promise<string> {
  const sm = new SecretsManagerClient({ region });
  const secret = await sm.send(
    new GetSecretValueCommand({ SecretId: secretArn }),
  );
  const raw = secret.SecretString?.trim() ?? '';
  if (!raw) {
    throw new Error('Secret has no SecretString');
  }

  if (raw.startsWith('postgresql://') || raw.startsWith('postgres://')) {
    return raw;
  }

  let parsed: Record<string, unknown>;
  try {
    parsed = JSON.parse(raw) as Record<string, unknown>;
  } catch {
    throw new Error(
      'Database secret must be a postgresql:// URL or JSON with a url field',
    );
  }

  const direct =
    (typeof parsed.url === 'string' && parsed.url) ||
    (typeof parsed.DATABASE_URL === 'string' && parsed.DATABASE_URL);
  if (direct) {
    return direct;
  }

  const username = String(parsed.username ?? '');
  const password = String(parsed.password ?? '');
  const host = String(parsed.host ?? '');
  if (!username || !password || !host) {
    throw new Error(
      'Database secret JSON must include url or username/password/host',
    );
  }
  const user = encodeURIComponent(username);
  const pass = encodeURIComponent(password);
  const port = Number(parsed.port ?? 5432);
  const db = String(parsed.dbname ?? 'geezee');
  return `postgresql://${user}:${pass}@${host}:${port}/${db}?sslmode=require`;
}