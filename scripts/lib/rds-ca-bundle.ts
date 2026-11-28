import { mkdir, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const RDS_CA_URL =
  'https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem';

const __dirname = dirname(fileURLToPath(import.meta.url));
const BUNDLE_PATH = join(
  __dirname,
  '..',
  '..',
  'node_modules',
  '.cache',
  'rds-global-bundle.pem',
);

/** PEM path for NODE_EXTRA_CA_CERTS when migrating to RDS from a laptop. */
export async function ensureRdsCaBundlePath(): Promise<string> {
  await mkdir(dirname(BUNDLE_PATH), { recursive: true });
  const res = await fetch(RDS_CA_URL);
  if (!res.ok) {
    throw new Error(`Failed to download RDS CA bundle (${res.status})`);
  }
  const pem = await res.text();
  await writeFile(BUNDLE_PATH, pem, 'utf8');
  return BUNDLE_PATH;
}