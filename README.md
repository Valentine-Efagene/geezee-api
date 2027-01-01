# Geezee API (Spring Boot)

Java 17 + Spring Boot 3 on **AWS Lambda** (`geezee-api-{stage}`). Storefront is a **separate repo** ([`../web/`](../web/)).

| Path | Role |
|------|------|
| `src/` | Spring Boot API (JDBC, security, Paystack, catalog, …) |
| `src/main/resources/db/migration/` | **Flyway** SQL migrations |
| `infra/aws/` | CDK — RDS, media S3, SES (deploy tooling only) |
| `serverless.yml` | Lambda packaging |
| `docker-compose.yml` | Local Postgres |
| `infra/k8s/` | Test stack on local Kubernetes |
| `infra/test-runner/` | Optional spot server for tests |

No Node/Drizzle/Nest — schema changes are Flyway migrations in this repo.

## Local

```bash
npm run dev:db
mvn spring-boot:run -Dspring-boot.run.profiles=local   # Flyway runs on startup (local profile)
```

Port **30002** with local profile. Web (sibling repo): `cd ../web && npm run dev:java`.

## Deploy

```bash
npm run aws:deploy:infra          # STAGE=prod by default; RUN_MIGRATE=true applies Flyway after CDK
npm run aws:deploy:api            # Flyway against RDS, then build + Serverless deploy (SKIP_MIGRATE=true to skip)
npm run db:migrate:aws            # Flyway only (Secrets Manager + mvn flyway:migrate)
```

**Prod RDS already migrated with Drizzle?** One-time: `FLYWAY_BASELINE=true FLYWAY_BASELINE_VERSION=9 npm run db:migrate:aws`.

See [docs/CUTOVER.md](docs/CUTOVER.md).

## Claude connector

The owner can look things up in the shop from Claude. It cannot change anything. See [docs/CLAUDE-CONNECTOR.md](docs/CLAUDE-CONNECTOR.md).

## End-to-end tests

Journeys over real HTTP against the [test stack](infra/k8s/README.md)'s Postgres, each in its own folder with a `report.md`: see [e2e](src/test/java/com/geezee/api/e2e/README.md). Needs Docker Desktop with Kubernetes turned on.

```bash
npm run test:e2e
```

If memory is short it offers the [spot runner](infra/test-runner/README.md) instead.

## Checking against the real Paystack

The other tests use a [stand-in](infra/k8s/stand-ins/server.mjs) for Paystack. Before a release that touches payments, check
that the real one still behaves the same. It uses Paystack's test mode, so no real money moves.

1. In Paystack's dashboard, in test mode, create a restricted key that can take and read payments, make and read refunds, and read settlements.
2. Put `PAYSTACK_TEST_KEY=rk_test_...` in `.env.paystack-test`. Git ignores it.
3. Run `npm run test:paystack`, open the link it prints and pay with Paystack's successful test card.

It checks paying, the fee, refunds and refused repeats. It does not cover webhooks, which need a public address, or payouts:
check those on the live account.
