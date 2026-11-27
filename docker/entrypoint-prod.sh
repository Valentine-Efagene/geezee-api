#!/bin/sh
set -e
cd /app
npm run db:migrate
if [ "${SEED_CATALOG:-true}" = "true" ]; then
  npm run db:seed
fi
exec node dist/main.js