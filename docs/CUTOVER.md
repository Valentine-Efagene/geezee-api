# API cutover (Nest → Java)

Two repos only: **api** (this Spring app) and **web** (Next.js).

- **Schema:** Flyway under `src/main/resources/db/migration/` (formerly Drizzle).
- **AWS app runtime:** Spring on Lambda only.

## Deploy

```bash
STAGE=prod npm run aws:deploy:infra    # optional: RUN_MIGRATE=true
STAGE=prod npm run aws:deploy:api
npm run sls:info
```

## Local

```bash
npm run dev:db
mvn spring-boot:run -Dspring-boot.run.profiles=local
```