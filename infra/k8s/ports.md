# Ports on this computer

| What | Port | Where it runs |
| ---- | ---- | ------------- |
| Site, one for each slot | 3130, 3131, 3132 | this computer |
| API as the site calls it (records requests, simulates outages) | 3140, 3141, 3142 | this computer |
| API | 3150, 3151, 3152 | cluster |
| Stand-ins for Paystack, email, photos, Google and the leaked-password check | 3160, 3161, 3162 | cluster |
| Postgres (`geezee_uat`, `geezee_uat_1`, `geezee_uat_2`, `geezee_e2e`) | 5436 | cluster |
| Dev stack: site, API, stand-ins, Postgres | 3230, 3250, 3260, 5437 | cluster |

None of these is used by:

- Geezee development: site 3000, API 30001 and 30002, Postgres 5435
- QShelter's local stacks: 1025, 1026, 3099, 3110, 3111, 3120, 3121, 5433, 5434, 6380, 6381, 8025, 8026, 9000 to 9003

The ports are set in [`values.yaml`](helm/geezee-test/values.yaml) (dev: `values-dev.yaml`), and again in `web/e2e/uat/support/stack.ts`. Change
both together. Docker Desktop opens the cluster's ports to your local network too. They hold only made-up data, and the
database password is random.
