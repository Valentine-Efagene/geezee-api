import {
  GetSecretValueCommand,
  SecretsManagerClient,
} from '@aws-sdk/client-secrets-manager';

async function loadJsonSecret(
  arn: string,
): Promise<Record<string, string>> {
  const client = new SecretsManagerClient({});
  const out = await client.send(new GetSecretValueCommand({ SecretId: arn }));
  return JSON.parse(out.SecretString ?? '{}') as Record<string, string>;
}

/**
 * Serverless passes secret ARNs only (no plaintext in the Lambda env).
 * Load into `process.env` before ConfigModule validates.
 */
export async function ensureLambdaSecrets(): Promise<void> {
  const existingJwt = process.env.JWT_SECRET?.trim() ?? '';
  if (existingJwt.length < 32) {
    const arn = process.env.JWT_SECRET_ARN?.trim();
    if (arn) {
      const parsed = await loadJsonSecret(arn);
      const secret = parsed.secret?.trim() ?? '';
      if (secret.length < 32) {
        throw new Error('JWT secret from Secrets Manager is missing or too short');
      }
      process.env.JWT_SECRET = secret;
    }
  }

  if (!process.env.PAYSTACK_SECRET_KEY?.trim()) {
    const arn = process.env.PAYSTACK_SECRET_ARN?.trim();
    if (arn) {
      const parsed = await loadJsonSecret(arn);
      const secretKey = parsed.secretKey?.trim() ?? '';
      if (secretKey) {
        process.env.PAYSTACK_SECRET_KEY = secretKey;
      }
      const publicKey = parsed.publicKey?.trim();
      if (publicKey) {
        process.env.PAYSTACK_PUBLIC_KEY = publicKey;
      }
    }
  }
}