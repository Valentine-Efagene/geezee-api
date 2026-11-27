import {
  GetSecretValueCommand,
  SecretsManagerClient,
} from '@aws-sdk/client-secrets-manager';

/**
 * Serverless passes `JWT_SECRET_ARN` only (no plaintext in the Lambda env).
 * Load into `process.env.JWT_SECRET` before ConfigModule validates.
 */
export async function ensureLambdaSecrets(): Promise<void> {
  const existing = process.env.JWT_SECRET?.trim() ?? '';
  if (existing.length >= 32) return;

  const arn = process.env.JWT_SECRET_ARN?.trim();
  if (!arn) return;

  const client = new SecretsManagerClient({});
  const out = await client.send(new GetSecretValueCommand({ SecretId: arn }));
  const parsed = JSON.parse(out.SecretString ?? '{}') as { secret?: string };
  const secret = parsed.secret?.trim() ?? '';
  if (secret.length < 32) {
    throw new Error('JWT secret from Secrets Manager is missing or too short');
  }
  process.env.JWT_SECRET = secret;
}