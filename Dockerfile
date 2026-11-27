FROM node:22-alpine AS base

WORKDIR /app

RUN apk add --no-cache libc6-compat

COPY package.json package-lock.json ./
RUN npm ci --ignore-scripts

COPY . .

FROM base AS dev

EXPOSE 3001

ENTRYPOINT ["/app/docker/entrypoint-dev.sh"]

FROM base AS test

ENTRYPOINT ["/app/docker/entrypoint-test.sh"]

FROM base AS production

RUN npm run build

EXPOSE 3001

ENV NODE_ENV=production

RUN chmod +x /app/docker/entrypoint-prod.sh

ENTRYPOINT ["/app/docker/entrypoint-prod.sh"]