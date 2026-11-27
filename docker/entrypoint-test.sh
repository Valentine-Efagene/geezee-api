#!/bin/sh
set -e
cd /app
npm run db:migrate
npm run test
npm run test:e2e