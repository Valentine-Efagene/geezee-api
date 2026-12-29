# API cutover (Nest → Java)

Two repos only: **api** (this Spring app) and **web** (Next.js).

- **Schema:** Flyway under `src/main/resources/db/migration/` (formerly Drizzle).
- **AWS app runtime:** Spring on Lambda only.

## Deploy

```bash
STAGE=prod npm run aws:deploy:infra    # optional: RUN_MIGRATE=true after CDK
STAGE=prod npm run aws:deploy:api      # Flyway, then Lambda (SKIP_MIGRATE=true to skip)
npm run sls:info
```

## Local

```bash
npm run dev:db
mvn spring-boot:run -Dspring-boot.run.profiles=local
```