# Geezee API (Spring Boot)

Java 17 + Spring Boot 3 on **AWS Lambda** (`geezee-api-{stage}`). Storefront is a **separate repo** ([`../web/`](../web/)).

| Path | Role |
|------|------|
| `src/` | Spring Boot API (JDBC, security, Paystack, catalog, …) |
| `src/main/resources/db/migration/` | **Flyway** SQL migrations |
| `infra/aws/` | CDK — RDS, media S3, SES (deploy tooling only) |
| `serverless.yml` | Lambda packaging |
| `docker-compose.yml` | Local Postgres |

No Node/Drizzle/Nest — schema changes are Flyway migrations in this repo.

## Local

```bash
npm run dev:db
mvn spring-boot:run -Dspring-boot.run.profiles=local   # Flyway runs on startup (local profile)
```

Port **30002** with local profile. Web (sibling repo): `cd ../web && npm run dev:java`.

## Deploy

```bash
npm run aws:deploy:infra          # STAGE=prod by default; RUN_MIGRATE=true applies Flyway to RDS
npm run aws:deploy:api
npm run db:migrate:aws            # Flyway only (Secrets Manager + mvn flyway:migrate)
```

**Prod RDS already migrated with Drizzle?** One-time: `FLYWAY_BASELINE=true FLYWAY_BASELINE_VERSION=9 npm run db:migrate:aws`.

See [docs/CUTOVER.md](docs/CUTOVER.md).