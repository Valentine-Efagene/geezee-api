# Geezee API — AWS (CDK)

Region: **`us-east-1`**. Stacks per stage:

| Stack | Id | Contents |
|-------|-----|----------|
| Database | `GeezeeDb-{stage}` | Aurora Serverless v2 (0–2 ACU, auto-pause), Secrets Manager, Data API |
| API | `GeezeeApi-{stage}` | Lambda (Nest), HTTP API, JWT secret |

## Prerequisites

1. [AWS CLI](https://aws.amazon.com/cli/) configured (`aws sts get-caller-identity`)
2. **Default VPC** in `us-east-1` (CDK looks it up at synth/deploy)
3. Node 20+ at repo root for `npm run build`

## One-command deploy (recommended)

From **`api/`** repo root:

```bash
# First dev deploy: open DB to your IP for migrations
export MIGRATE_ALLOW_CIDR="$(curl -s https://checkip.amazonaws.com)/32"
export RUN_MIGRATE=true
export CORS_ORIGINS=http://localhost:3000   # or Amplify URL later
npm run aws:deploy
```

Optional seed after migrate:

```bash
export RUN_SEED=true   # same run as above, or second deploy after DB exists
```

Prod:

```bash
STAGE=prod CORS_ORIGINS=https://your-storefront.example npm run aws:deploy
```

Scripts: [`scripts/aws-deploy.sh`](../../scripts/aws-deploy.sh) · [`scripts/aws-destroy.sh`](../../scripts/aws-destroy.sh)

## Teardown

```bash
# dev — removes API + Aurora
npm run aws:destroy
```

```bash
# prod — Lambda/API only unless you changed protection; Aurora may RETAIN
STAGE=prod FORCE=true npm run aws:destroy
```

`GeezeeDb-prod` uses **deletion protection** and **RETAIN** on the cluster. Expect to finish cleanup in RDS if you truly delete prod data.

## Manual CDK

```bash
cd api && npm run build
cd infra/aws && npm ci
npx cdk bootstrap aws://$(aws sts get-caller-identity --query Account --output text)/us-east-1
npx cdk deploy --all -c stage=dev -c corsOrigin=http://localhost:3000 \
  -c migrateAllowCidr=203.0.113.10/32
```

Context keys:

| Key | Purpose |
|-----|---------|
| `stage` | `dev` \| `prod` |
| `corsOrigin` | Comma-separated CORS origins (same as `CORS_ORIGINS` env in script) |
| `migrateAllowCidr` | Dev: `x.x.x.x/32` for drizzle migrate/seed over Postgres |
| `maxAcu` | Aurora max ACU (default `2`) |

## Migrations without full redeploy

```bash
export DB_SECRET_ARN=$(aws cloudformation describe-stacks --stack-name GeezeeDb-dev --region us-east-1 \
  --query "Stacks[0].Outputs[?OutputKey=='SecretArn'].OutputValue" --output text)
npm run db:migrate:aws
```

Requires `migrateAllowCidr` on the Db stack and cluster **publicly accessible** (dev only).

## Verify

```bash
API=$(aws cloudformation describe-stacks --stack-name GeezeeApi-dev --region us-east-1 \
  --query "Stacks[0].Outputs[?OutputKey=='ApiUrl'].OutputValue" --output text)
curl -sS "${API}/health"
curl -sS "${API}/health/db"
```

## Troubleshooting

| Issue | Fix |
|-------|-----|
| VPC lookup fails | Enable default VPC in `us-east-1` or create one |
| Migrate timeout | Redeploy with `-c migrateAllowCidr=$(curl -s https://checkip.amazonaws.com)/32` |
| CORS from storefront | Redeploy API with `CORS_ORIGINS` = exact origin (scheme + host) |
| `cdk deploy` order | Api stack depends on Db; use `deploy --all` |