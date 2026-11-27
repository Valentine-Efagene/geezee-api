# Local Kubernetes (dev only)

AWS **production** runs the API on **Lambda + HTTP API** (**Serverless**, `api/serverless.ts`; infra is CDK-only in `infra/aws`). This folder is **local dev** only: Nest API in-cluster, **Postgres on the host** via Docker Compose (persistent volume).

## Prerequisites

- Kubernetes cluster (Docker Desktop → Enable Kubernetes, or kind/minikube)
- `kubectl`, `docker`
- **Context:** with Docker Desktop, use `kubectl config use-context docker-desktop` (the start script does this when that context exists)
- Enough disk for image builds; if Docker fails with **no space left**, run `docker system prune` and retry

## Apply

```bash
npm run dev:k8s
# or: bash scripts/k8s-dev-up.sh
```

This starts **Postgres** (`docker compose up -d postgres`), builds the API image, applies the local overlay, and waits for the API rollout. The API connects to Compose Postgres at `host.docker.internal:<port>`. Set **`GEEZEE_PG_HOST_PORT`** (default **5435**) before `npm run dev:k8s` — the same value publishes Compose on the host and updates the K8s secret + init wait script (generated under `.generated/`, gitignored).

```bash
export GEEZEE_PG_HOST_PORT=5436   # if 5435 is taken
npm run dev:k8s
```

Database only (keeps data between API runs):

```bash
npm run dev:db
```

API access from your Mac (NodePort is often not published on Docker Desktop):

```bash
kubectl port-forward -n geezee svc/geezee-api 30001:80
```

Then set `NEXT_PUBLIC_API_URL=http://localhost:30001` and `curl http://localhost:30001/health`.

**OpenAPI (Swagger UI):** [http://localhost:30001/docs](http://localhost:30001/docs) · JSON at `/docs/openapi.json` (disabled when `STAGE=prod` unless `ENABLE_SWAGGER=true`).

## Teardown

```bash
npm run k8s:down          # removes API from the cluster; Postgres container keeps running
npm run docker:down       # stops Postgres and other compose services
```