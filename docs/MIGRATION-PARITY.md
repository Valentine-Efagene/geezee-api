# Migration parity (Nest → Spring)

**Runtime:** Spring Boot only. Nest removed.

Schema: **Flyway** in [`src/main/resources/db/migration/`](../src/main/resources/db/migration/).

See [CUTOVER.md](./CUTOVER.md).

## Checklist

- [ ] `npm run aws:deploy:api` per stage (after `aws:deploy:infra`)
- [ ] `NEXT_PUBLIC_API_URL` on Amplify (web repo)