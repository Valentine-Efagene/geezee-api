import { existsSync } from 'node:fs';
import { mkdir, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const RDS_CA_URL =
  'https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem';

const bundlePath = join(
  dirname(fileURLToPath(import.meta.url)),
  '..',
  '.cache',
  'rds-global-bundle.pem',
);

/** PEM path for NODE_EXTRA_CA_CERTS when migrating to Aurora from a laptop. */
export async function ensureRdsCaBundlePath(): Promise<string> {
  if (existsSync(bundlePath)) {
    return bundlePath;
  }
  await mkdir(dirname(bundlePath), { recursive: true });
  const res = await fetch(RDS_CA_URL);
  if (!res.ok) {
    throw new Error(`Failed to download RDS CA bundle (${res.status})`);
  }
  await writeFile(bundlePath, await res.text(), 'utf8');
  return bundlePath;
}