#!/usr/bin/env bash
# Create gitignored seed-assets/ from the tracked example manifest.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="${ROOT}/seed-assets"
EXAMPLE="${ROOT}/seed-assets.example/catalog.manifest.example.json"

if [[ -f "${DEST}/catalog.json" ]]; then
  echo "seed-assets/catalog.json already exists."
  exit 0
fi

mkdir -p "${DEST}/photos"
cp "${EXAMPLE}" "${DEST}/catalog.json"
echo "Created ${DEST}/ (catalog.json + photos/). Add images under photos/<product-slug>/."
echo "Edit catalog.json or merge in more rows from src/db/seed-catalog.ts as needed."