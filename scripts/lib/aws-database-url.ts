import { GetSecretValueCommand, SecretsManagerClient } from '@aws-sdk/client-secrets-manager';

export async function databaseUrlFromSecret(
  secretArn: string,
  region = process.env.AWS_REGION ?? 'us-east-1',
): Promise<string> {
  const sm = new SecretsManagerClient({ region });
  const secret = await sm.send(
    new GetSecretValueCommand({ SecretId: secretArn }),
  );
  if (!secret.SecretString) {
    throw new Error('Secret has no SecretString');
  }
  const parsed = JSON.parse(secret.SecretString) as {
    username: string;
    password: string;
    host: string;
    port?: number;
    dbname?: string;
  };
  const user = encodeURIComponent(parsed.username);
  const pass = encodeURIComponent(parsed.password);
  const port = parsed.port ?? 5432;
  const db = parsed.dbname ?? 'geezee';
  return `postgresql://${user}:${pass}@${parsed.host}:${port}/${db}?sslmode=require`;
}