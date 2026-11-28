# Geezee AWS — CDK (infra only)

Region: **`us-east-1`**. **CDK deploys shared infrastructure only.** The HTTP API runs on the **Serverless Framework** (`api/serverless.ts`).

| Stack | Id | Contents |
|-------|-----|----------|
| Infra | `Geezee-{stage}` | **RDS PostgreSQL** `db.t4g.micro` (always on), JWT ref, media S3 + CloudFront, SSM params |
| Email | `GeezeeEmail-dev` | SES + Route53 (`mail.valentyne.net`) |

## Database

CDK provisions **RDS PostgreSQL 16** on **`db.t4g.micro`** (Single-AZ, 20 GB gp3). Credentials live in Secrets Manager **`geezee/{stage}/database`** (JSON with `username`, `password`, `host`).

Lambda (no VPC) connects over the **public** endpoint with **TLS** (`pg` + `DATABASE_URL` loaded at cold start).

Approximate cost: **~$15–20/mo** per stage (instance + storage).

```bash
STAGE=dev npm run db:migrate:aws
```

## Deploy

From **`api/`**:

```bash
RUN_MIGRATE=true npm run aws:deploy:infra
# Lambda unchanged — only when needed:
npm run aws:deploy:api
```

Prerequisites: default VPC in `us-east-1`, Secrets Manager secret **`geezee/{stage}/jwt`** (JWT signing key).

**Note:** If you previously created a manual `geezee/{stage}/database` secret for an external host, delete it before CDK deploy so RDS can own that name.

## Teardown

```bash
npm run aws:destroy
```

Delete legacy **Aurora** clusters in the RDS console if they remain from older deploys.

See [api/README.md](../../README.md) for Paystack, Amplify, and email setup.