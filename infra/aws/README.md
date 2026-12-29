# Geezee AWS — CDK (infra only)

Region: **`us-east-1`**. **CDK deploys shared infrastructure only.** The HTTP API is Spring Boot on Lambda ([`../../serverless.yml`](../../serverless.yml)).

| Stack | Id | Contents |
|-------|-----|----------|
| Infra | `Geezee-{stage}` | **RDS PostgreSQL** `db.t4g.micro` (always on), JWT ref, media S3 + CloudFront, SSM params |
| Email | `GeezeeEmail-dev` | SES + Route53 (`mail.geezeehairs.com`) |
| API domain | `GeezeeApiDomain-{stage}` | `api.geezeehairs.com` → Serverless HTTP API (ACM + API Gateway + Route53) |

## Database

CDK provisions **RDS PostgreSQL 16** on **`db.t4g.micro`** (Single-AZ, 20 GB gp3). Credentials live in Secrets Manager **`geezee/{stage}/database`** (JSON with `username`, `password`, `host`).

Lambda (no VPC) connects over the **public** endpoint with **TLS** (`pg` + `DATABASE_URL` loaded at cold start).

Approximate cost: **~$15–20/mo** per stage (instance + storage).

```bash
cd ../.. && npm run db:migrate:aws   # Flyway via Maven (prod by default)
```

## Deploy

From **API repo root**:

```bash
npm run aws:deploy:infra          # optional: RUN_MIGRATE=true after CDK
npm run aws:deploy:api            # runs Flyway before Lambda (SKIP_MIGRATE=true to skip)
```

`aws:deploy:api` on **prod** also runs `aws:deploy:api-domain` (unless `SKIP_API_DOMAIN=true`), which points **`https://api.geezeehairs.com`** at the Lambda HTTP API. Set Amplify `NEXT_PUBLIC_API_URL` and Paystack’s live webhook to that origin (see stack output `PaystackWebhookUrl`). Re-run `npm run aws:deploy:api-domain` after a full Serverless remove/recreate if the API id changes.

Prerequisites: default VPC in `us-east-1`, Secrets Manager secret **`geezee/{stage}/jwt`** (JWT signing key).

**Note:** If you previously created a manual `geezee/{stage}/database` secret for an external host, delete it before CDK deploy so RDS can own that name.

## Cost pause (default when “pausing AWS”)

Stop **RDS compute** only. CDK (`Geezee-{stage}`), SSM (`/geezee/{stage}/…`), Secrets Manager, media S3/CloudFront, and **Serverless** stay deployed. Same API URL; data is kept.

```bash
npm run aws:pause
npm run aws:resume
```

While RDS is stopped, `GET /health/db` fails and Paystack webhooks cannot persist orders until you resume. **SSM is not torn down** (negligible cost anyway).

AWS auto-starts a stopped instance after at most **7 days** — re-pause within a week if you want to stay on minimal spend.

Prod:

```bash
STAGE=prod FORCE=true npm run aws:pause
STAGE=prod FORCE=true npm run aws:resume
```

Optional migrations after resume:

```bash
RUN_MIGRATE=true npm run aws:resume
```

| You mean | Command |
|--------|---------|
| Pause spend, keep data and URL | `aws:pause` / `aws:resume` |
| Delete infra only (dev RDS destroyed) | `aws:destroy:infra` |
| Remove API + infra | `aws:destroy` |

## Teardown

```bash
npm run aws:destroy
```

Delete legacy **Aurora** clusters in the RDS console if they remain from older deploys.

See [README.md](../../../README.md) for Paystack, Amplify, and email setup.