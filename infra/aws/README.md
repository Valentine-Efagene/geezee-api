# Geezee AWS — CDK (infra only)

Region: **`us-east-1`**. **CDK deploys shared infrastructure only.** The HTTP API runs on the **Serverless Framework** (`api/serverless.ts`).

| Stack | Id | Contents |
|-------|-----|----------|
| Infra | `Geezee-{stage}` | Aurora Serverless v2, DB + JWT Secrets Manager, Data API |

Legacy stack name `GeezeeDb-{stage}` may still exist in AWS until you replace it. Until then, set `CDK_INFRA_STACK=GeezeeDb-dev` when deploying Serverless (or in your shell for scripts).

## Prerequisites

1. [AWS CLI](https://aws.amazon.com/cli/) configured (`aws sts get-caller-identity`)
2. Default VPC in `us-east-1`
3. [Serverless Framework](https://www.serverless.com/) via `npm ci` in `api/` (devDependency)

## Deploy

From **`api/`**:

```bash
# Infra + API + optional migrate/seed
export MIGRATE_ALLOW_CIDR="$(curl -s https://checkip.amazonaws.com)/32"
export RUN_MIGRATE=true
export CORS_ORIGINS=http://localhost:3000
npm run aws:deploy
```

Split:

```bash
npm run aws:deploy:infra   # CDK Geezee-dev only
npm run aws:deploy:api     # serverless deploy (needs infra stack outputs)
```

Prod:

```bash
STAGE=prod CORS_ORIGINS=https://your-storefront.example npm run aws:deploy
```

## Serverless API

- **Service:** `geezee-api`
- **Function:** `geezee-api-{stage}`
- **Handler:** `dist/lambda.handler` (Nest + `@vendia/serverless-express`)
- **Env:** Pulled from CloudFormation outputs on `Geezee-{stage}` (`ClusterArn`, `SecretArn`, `JwtSecretArn`, `DatabaseName`)

Swagger (non-prod): `{ApiUrl}/docs` and `{ApiUrl}/docs/openapi.json`.

## Teardown

```bash
npm run aws:destroy
```

Removes Serverless stack first, then legacy `GeezeeApi-*` CDK stack if present, then `Geezee-*`.

## Manual CDK

```bash
cd api/infra/aws && npm ci
npx cdk deploy Geezee-dev -c stage=dev -c migrateAllowCidr=203.0.113.10/32
```

Context: `stage`, `migrateAllowCidr`, `maxAcu`, optional `mediaCorsOrigins` (comma-separated).

## Transactional email (SES + Route53)

Hosted zone **`valentyne.net`** (`Z03672611MBS6951D0YB7`) in this account. Stack **`GeezeeEmail-dev`** verifies **`mail.valentyne.net`**, adds DKIM/SPF/DMARC (same pattern as Zoa’s `mail.zaynababdussalam.com`).

```bash
cd api/infra/aws && npm ci
npx cdk deploy GeezeeEmail-dev -c stage=dev
```

Outputs are also in **Systems Manager Parameter Store** (`/geezee/dev/…`, type **String**). `serverless.ts` pulls them at deploy via `${ssm:…}` — redeploy **`GeezeeDb-dev`** and **`GeezeeEmail-dev`** before `npm run aws:deploy:api` when infra changes.

| Parameter Store path | Source |
|----------|--------|
| `/geezee/{stage}/db/cluster-arn` | Aurora |
| `/geezee/{stage}/db/secret-arn` | RDS credentials secret (ARN only; password in SM) |
| `/geezee/{stage}/db/name` | `geezee` |
| `/geezee/{stage}/media/*` | S3 + CloudFront |
| `/geezee/{stage}/email/from-address` | SES stack |

**Temporary alternative:** you can send immediately from the existing verified domain `mail.zaynababdussalam.com` by setting `EMAIL_FROM=Geezee <noreply@mail.zaynababdussalam.com>` (no new DNS).

Account already has **SES production access** (not sandbox-limited).

## Product media (S3 + CloudFront)

The infra stack includes a private **S3** bucket and **CloudFront** distribution (Price Class 100, suitable for AWS Free Tier allowances in dev).

Outputs: `MediaBucketName`, `MediaCdnBaseUrl` — consumed by Serverless as `MEDIA_BUCKET` and `MEDIA_CDN_BASE_URL` for admin presigned uploads.

After CDK deploy, redeploy the API (`npm run aws:deploy:api`). Admin routes: `POST /admin/media/upload-url` (Bearer + `admin` role).

## Migrations

```bash
export DB_SECRET_ARN=$(aws cloudformation describe-stacks --stack-name Geezee-dev --region us-east-1 \
  --query "Stacks[0].Outputs[?OutputKey=='SecretArn'].OutputValue" --output text)
STAGE=dev npm run db:migrate:aws
```

Use `--stack-name GeezeeDb-dev` if the legacy stack name is still in the account.

## Legacy

- **`GeezeeApi-{stage}`** — old CDK Lambda + HTTP API; destroy when Serverless is live.
- **`GeezeeDb-{stage}`** — old infra stack id; use `CDK_INFRA_STACK=GeezeeDb-dev` with Serverless until you recreate infra as `Geezee-dev`.