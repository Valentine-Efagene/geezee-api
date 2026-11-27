#!/bin/sh
set -e
cd /app
npm run db:migrate
npm run db:seed
exec npm run start:dev