# Geezee API

Spring Boot API. The site is a separate repo next to this one, `../web`. See `README.md` and `.cursor/rules/`.

## Where to run tests

- **Run tests on this computer by default**, on the `geezee-test` stack in Docker Desktop's Kubernetes: see `infra/k8s/README.md`.
- `npm run test:e2e`, and `npm run uat` in `../web`, check memory before they start. If memory is short they start nothing, exit
  with code 3 and say so. Then **ask the user**: the spot runner, or this computer anyway (`TEST_LOCAL=1`)?
- You can also offer the spot runner before a long run, such as every browser journey, when other work needs the memory.
- **The spot runner is a paid AWS server. Never start it without the user's approval for that run.** Say what would run. After a
  yes, use `infra/test-runner/runner.sh start --yes ...`: see `infra/test-runner/README.md`.
- Run `npm run test:down` when you no longer need the stack. It holds memory while it is up.
- Never point these scripts at another cluster, and leave the `qshelter-test` namespace alone.
