# Geezee API

NestJS API on **AWS Lambda** (CDK), **local API on Kubernetes**, **Postgres** (Docker Compose locally / **Aurora Serverless v2** in AWS via RDS Data API), **JWT auth**. Storefront is a separate **Next.js** repo; integration is HTTP/OpenAPI only.

Docs: [docs/PRD.md](./docs/PRD.md) · [docs/IMPLEMENTATION-GAP.md](./docs/IMPLEMENTATION-GAP.md)

## Layout

```
src/              NestJS + Drizzle (+ Lambda handler)
infra/k8s/        Local dev (API in-cluster; Postgres via compose)
infra/aws/        CDK — Aurora + Lambda + HTTP API (us-east-1)
docker-compose.yml
scripts/          k8s dev up/down, db-migrate-aws, local overlay render
```

## Auth

Email + password in Postgres; [`@nestjs/authentication`](https://docs.nestjs.com/tutorials/rest-api-jwt-authentication) with rotating refresh tokens.

Paths: `POST /auth/sign-up`, `/auth/token`, `/auth/token/refresh`, `/auth/token/revoke`, `GET /me`, plus email/password reset flows.

OpenAPI: **`/docs`** (JSON at `/docs/openapi.json`). Disabled in prod unless `ENABLE_SWAGGER=true`.

## Database

| Environment | Driver | Connection |
|-------------|--------|------------|
| Local / k8s / Docker | `postgres` | `DATABASE_URL` → Compose Postgres |
| AWS Lambda (`dev` / `prod`) | `aws-data-api` | CDK sets `DB_CLUSTER_ARN`, `DB_SECRET_ARN`, `DB_NAME` |

Local migrations:

```bash
npm run db:migrate
```

AWS (after CDK database stack):

```bash
# Dev: allow your IP for migrate (one-time or when your IP changes)
cd infra/aws
npx cdk deploy GeezeeDb-dev -c stage=dev -c migrateAllowCidr=<your-ip>/32

export DB_SECRET_ARN=<SecretArn output>
npm run db:migrate:aws
```

Then deploy the API stack: `npx cdk deploy --all -c stage=dev`

Aurora: Serverless v2, **0–2 ACU**, **5 min auto-pause**, **Data API** (no RDS Proxy, **no Lambda in VPC**). Region: **`us-east-1`**.

## Local development

**Postgres** — Docker Compose on host port **`GEEZEE_PG_HOST_PORT`** (default **5435**).

**API** — Kubernetes (Docker Desktop, kind, or minikube):

```bash
cp .env.example .env
npm run dev:k8s               # compose postgres + build image + k8s overlay
npm run k8s:down              # remove API from cluster (Postgres keeps running)
npm run docker:down           # stop Postgres when done
```

Forward the in-cluster service (required on many Mac setups):

```bash
kubectl port-forward -n geezee svc/geezee-api 30001:80
```

Point the web app at `NEXT_PUBLIC_API_URL=http://localhost:30001`.

Details: [infra/k8s/README.md](./infra/k8s/README.md).

### Compose-only API

```bash
npm run dev:db
npm run dev:compose           # API on :3001 with live-mounted src
```

### Host Nest (optional)

```bash
npm run dev:local
```

### API tests (Docker)

```bash
npm run test:docker
```

## Deploy to AWS

**Runbook:** [infra/aws/README.md](./infra/aws/README.md)

```bash
# First dev deploy (migrations included)
export MIGRATE_ALLOW_CIDR="$(curl -s https://checkip.amazonaws.com)/32"
export RUN_MIGRATE=true
export CORS_ORIGINS=http://localhost:3000
npm run aws:deploy
```

```bash
# Tear down dev
npm run aws:destroy
```

JWT and DB credentials are **CDK-managed** (Secrets Manager). Region: **`us-east-1`**.

## Health

- `GET /health`
- `GET /health/db`
- `GET /auth/me` (Bearer token)