# Test stack on local Kubernetes

The API, Postgres and stand-ins for every outside service, in Docker Desktop's Kubernetes. The browser journeys and the API
e2e tests use it. Production stays on AWS and uses nothing here.

Needs Docker Desktop with Kubernetes turned on (Settings → Kubernetes), `kubectl` and `helm`.

```bash
npm run test:setup              # in this repo
cd ../web && npm run uat        # the browser journeys
cd ../api && npm run test:e2e   # the API journeys
npm run test:down               # gives the memory back
```

| Script | What it does |
| ------ | ------------ |
| `test:setup` | Builds the images, installs `geezee-test`, migrates and adds the reference data |
| `test:ensure` | Repairs the stack, or installs it if it is missing. Does not rebuild the API |
| `test:stack:ready` | Checks that everything answers. Changes nothing |
| `test:refresh-api` | Puts the current code and new migrations in the running stack. Keeps the data |
| `test:fresh` | Current code on brand-new databases. Every `npm run uat` starts with this |
| `test:db:prepare` | Applies the migrations already in the image, then the reference data |
| `db:truncate:test` | Clears test data. Keeps reference data: see [`truncate.sql`](truncate.sql) |
| `test:down` | Removes `geezee-test` and its data, and nothing else in the cluster |

Every script stops unless `kubectl` points at `docker-desktop`, or at `geezee-runner` on the
[spot runner](../test-runner/README.md) itself. `bash infra/k8s/test.sh` checks this.

## A shop to click through

```bash
npm run dev:setup     # http://localhost:3230
npm run dev:refresh   # the current code of both repos. Keeps the data
npm run dev:down      # removes it and its data
npm run dev:pass-days -- 1A2B3C4D 31   # makes that order's payments due 31 days sooner
```

This is the same chart in its own namespace, `geezee-dev`, with the site in the cluster and demo products from
[`seed-dev.sql`](seed-dev.sql). Test runs never touch it. No real payment or email is sent.

- Sign in as `owner@geezee.test` (dashboard) or `shopper@geezee.test`. The password for both is `geezee-dev-only`.
  The first time, the owner has to turn on two-step sign-in with an authenticator app, as on the live site.
- Read the newest email to an address at `http://localhost:3260/inbox/<email>`.
- The stand-ins forget payments when they restart, for example after Docker restarts. Older orders can then not be refunded.

## How it works

- **Slots.** Each parallel worker has its own API, stand-ins and database, because sign-in limits and the inbox are kept in
  memory. All share one Postgres. Three are installed by default. `TEST_SLOTS=1 npm run test:setup` installs one, and a
  browser run adds more if `UAT_WORKERS` (3) needs them.
- **Ports** are in [`ports.md`](ports.md).
- **No real services.** The API gets fake keys and the stand-ins' addresses, and inside its pod the names of the real
  Paystack, AWS and Google services lead nowhere. On the spot runner a network policy also blocks the internet. Docker
  Desktop does not enforce network policies.
- **Secrets** are made up by Helm on the first install and stay in the cluster. No env file is read.
- **Stand-ins** are in [`server.mjs`](stand-ins/server.mjs): a payment page with a good, a declined and a late card, an inbox
  at `/inbox/<email>`, photo uploads, Google's keys and one leaked password.
- **Reference data** is in [`seed.sql`](seed.sql): what a live shop has and the migrations do not add to an empty database.
- The API image exists only for tests. It runs the same code, with test settings from the chart.

## Memory

With three slots the pods use about 1 GB: about 250 MB for each API, 110 MB for Postgres and 20 MB for each stand-in. The
first build of the API image and the site needs more for a minute or two. Each worker also runs a browser and a copy of the site
on this computer.

`npm run uat` asks for about 4.6 GB with three workers and 3.2 GB with one, and offers the spot runner when that is not
available. Three workers stay the default. `UAT_WORKERS=1` is slower but lighter.
