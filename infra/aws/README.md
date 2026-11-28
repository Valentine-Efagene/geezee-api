# Geezee AWS — CDK (infra only)

Region: **`us-east-1`**. **CDK deploys shared infrastructure only.** The HTTP API runs on the **Serverless Framework** (`api/serverless.ts`).

| Stack | Id | Contents |
|-------|-----|----------|
| Infra | `Geezee-{stage}` | Aurora Serverless v2, JWT ref, media S3 + CloudFront, SSM params (`/geezee/{stage}/…`) |
| Email | `GeezeeEmail-dev` | SES + Route53 (`mail.valentyne.net`) |

## Prerequisites

1. [AWS CLI](https://aws.amazon.com/cli/) configured (`aws sts get-caller-identity`)
2. Default VPC in `us-east-1`
3. [Serverless Framework](https://www.serverless.com/) via `npm ci` in `api/` (devDependency)

## Deploy

From **`api/`**:

```bash
# Infra + API + optional migrate/seed (dev: CDK auto-allowlists your public IP for Postgres)
export RUN_MIGRATE=true
export CORS_ORIGINS=http://localhost:3000
npm run aws:deploy
```

Split:

```bash
npm run aws:deploy:infra   # CDK Geezee-{stage} (+ GeezeeEmail-dev on synth)
npm run aws:deploy:api     # serverless deploy (reads SSM params)
```

Prod:

```bash
STAGE=prod CORS_ORIGINS=https://your-storefront.example npm run aws:deploy
```

## Serverless API

- **Service:** `geezee-api`
- **Function:** `geezee-api-{stage}`
- **Handler:** `dist/lambda.handler` (Nest + `@vendia/serverless-express`)
- **Env:** Pulled from **Parameter Store** at deploy (`/geezee/{stage}/db|media|email|paystack/…`); JWT via Secrets Manager at Lambda cold start

Swagger (non-prod): `{ApiUrl}/docs` and `{ApiUrl}/docs/openapi.json`.

**Current API URL (dev):** run from `api/`:

```bash
npx serverless info --stage dev
# endpoint: ANY - https://….execute-api.us-east-1.amazonaws.com
```

## Storefront (Amplify) — `NEXT_PUBLIC_API_URL`

The Next.js app on Amplify (`geezee-frontend`, app id `d25g2ul96gjuuh`) reads the API base URL from **Amplify environment variables** at build time (do not commit `.env.production`).

After deploy, if the HTTP API URL changes, point Amplify at the new gateway:

```bash
# From api/ — resolve current dev endpoint
API_URL="$(npx serverless info --stage dev 2>/dev/null | sed -n 's/^endpoint: ANY - //p')"

# App-wide (all branches)
aws amplify update-app --app-id d25g2ul96gjuuh --region us-east-1 \
  --environment-variables "NEXT_PUBLIC_API_URL=${API_URL}"

# Or per branch (e.g. dev only)
aws amplify update-branch --app-id d25g2ul96gjuuh --branch-name dev --region us-east-1 \
  --environment-variables "NEXT_PUBLIC_API_URL=${API_URL}"
```

Trigger a new Amplify build after updating env vars. Ensure API **CORS** includes the storefront origin (see `CORS_ORIGINS` in `serverless.ts`).

## Paystack (SSM via main stack)

1. Copy `infra/aws/.env.secrets.example` → `infra/aws/.env.secrets` (gitignored).
2. Set `PAYSTACK_SECRET_KEY` / `PAYSTACK_PUBLIC_KEY`.
3. Redeploy CDK (`npm run aws:deploy:infra` or full `aws:deploy`) — updates `/geezee/{stage}/paystack/*` (SSM String).
4. Redeploy API (`npm run aws:deploy:api`) — Serverless resolves SSM into Lambda env.

Register in Paystack:

- **Webhook:** `{ApiUrl}/webhooks/paystack` (from `npm run sls:info -w api`)
- **Callback:** storefront `/checkout/complete` (API sets this via `CHECKOUT_CALLBACK_BASE_URL` on each initialize)

## Teardown

```bash
npm run aws:destroy
```

Removes Serverless stack first, then legacy `GeezeeApi-*` CDK stack if present, then `Geezee-*`.

## Manual CDK

```bash
cd api/infra/aws && npm ci
npx cdk deploy Geezee-dev -c stage=dev
```

Dev **operator IP** for DBeaver/drizzle: resolved at **synth** from [checkip.amazonaws.com](https://checkip.amazonaws.com) on the machine running CDK (override: `MIGRATE_ALLOW_CIDR` or `-c migrateAllowCidr=…/32`; skip: `CDK_SKIP_OPERATOR_IP=true` or `-c migrateAllowCidr=false`).

Context: `stage`, `infraStackId`, `migrateAllowCidr`, `maxAcu`, optional `mediaCorsOrigins` (comma-separated).

## Transactional email (SES + Route53)

Hosted zone **`valentyne.net`** (`Z03672611MBS6951D0YB7`) in this account. Stack **`GeezeeEmail-dev`** verifies **`mail.valentyne.net`**, adds DKIM/SPF/DMARC (same pattern as Zoa's `mail.zaynababdussalam.com`).

```bash
npx cdk deploy GeezeeEmail-dev -c stage=dev
```

Outputs are also in **Systems Manager Parameter Store** (`/geezee/dev/…`, type **String**). `serverless.ts` pulls them at deploy via `${ssm:…}` — redeploy **`Geezee-dev`** and **`GeezeeEmail-dev`** before `npm run aws:deploy:api` when infra changes.

## Media (admin uploads)

S3 bucket + CloudFront distribution (see `lib/media-construct.ts`).

Outputs: `MediaBucketName`, `MediaCdnBaseUrl` — mirrored to SSM for Serverless.

After CDK deploy, redeploy the API (`npm run aws:deploy:api`). Admin routes: `POST /admin/media/upload-url` (Bearer + `admin` role).

## Aurora pause + RDS Data API

Dev clusters use **Serverless v2 min 0 ACU** and **auto-pause** (~5 minutes idle). Lambda uses the **RDS Data API** (not TCP `pg`), which returns `DatabaseResumingException` while the cluster wakes (often **10–20s**).

The API wraps **every Data API call** with resume retries (`createResilientRdsDataClient`) and maps exhausted retries to **503** + `Retry-After`. The web app retries **503** on catalog and authenticated fetches.

Odd symptoms when the DB was asleep: shop works but **login/admin/checkout fail**, first request after idle **500s**, or **cold Lambda** failing during `OnModuleInit` bootstrap — usually missing retries on those paths before the transport-level fix.

## Migrations

```bash
export DB_SECRET_ARN=$(aws cloudformation describe-stacks --stack-name Geezee-dev --region us-east-1 \
  --query "Stacks[0].Outputs[?OutputKey=='SecretArn'].OutputValue" --output text)
STAGE=dev npm run db:migrate:aws
```

## Legacy stack name `GeezeeDb-{stage}`

CloudFormation cannot rename stacks in place. If your account still has **`GeezeeDb-dev`**, keep deploying that name until you migrate:

```bash
export CDK_INFRA_STACK=GeezeeDb-dev   # or: -c infraStackId=GeezeeDb-dev
npm run aws:deploy:infra
```

**Dev migration to `Geezee-dev`:** tear down the old stack (destroys dev data), then deploy without `CDK_INFRA_STACK` — or plan a manual resource import if you must keep Aurora.

Other legacy:

- **`GeezeeApi-{stage}`** — old CDK Lambda + HTTP API; destroy when Serverless is live.