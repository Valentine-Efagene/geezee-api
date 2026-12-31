# The site for the dev stack only. Production is built by Amplify.
FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,id=geezee-npm,target=/root/.npm npm ci --ignore-scripts --no-audit --no-fund
COPY . .
ARG NEXT_PUBLIC_API_URL NEXT_PUBLIC_SITE_URL
ENV NEXT_OUTPUT=standalone NEXT_IMAGES_UNOPTIMIZED=1 NEXT_TELEMETRY_DISABLED=1
RUN npx next build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production HOSTNAME=0.0.0.0 PORT=3000
COPY --from=build --chown=1000 /src/.next/standalone ./
COPY --from=build --chown=1000 /src/.next/static .next/static
COPY --from=build --chown=1000 /src/public public
USER 1000
CMD ["node", "server.js"]
