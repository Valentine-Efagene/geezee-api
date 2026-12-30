# Spot runner

Runs the tests on one temporary AWS spot server when this computer is short of memory. The server brings up the same
[test stack](../k8s/README.md) and the site, saves each result as it finishes, then terminates itself.

**It costs money, so nothing starts without the user's approval.** Agents: ask first, every time. Add `--yes` only after the
user has said yes to that run.

```bash
infra/test-runner/runner.sh start all            # asks for a typed "yes"
infra/test-runner/runner.sh wait                 # keep it running: it replaces the server if AWS takes it back
infra/test-runner/runner.sh fetch /some/folder   # results, logs, failure screenshots and traces
```

| Name | Runs |
| ---- | ---- |
| `all` | Everything below |
| `checks` | Web type check, web unit tests, API unit tests |
| `api-e2e` | Every API journey |
| `uats` | Every browser journey, with the coverage check |
| `uat/<journey>` | One browser journey, such as `uat/guest-checkout` |

- It tests the last commit of both checkouts. Add `--uncommitted` to include unsaved work, and `--api DIR` / `--web DIR` for
  other checkouts.
- **One server at most.** A lock enforces it. `--queue` waits for a turn.
- **Replaced only when AWS confirms it took the server back**, at most twice. The new one skips what already finished, so
  that run has no coverage check. Losing the connection, a crash or the time limit never starts another.
- **It ends itself** when done, and after 3 hours whatever happens. `runner.sh stop` ends it at once.
- **No secrets are sent.** Only files in Git go, and it stops if one looks like a settings file or a key. The test stack makes
  up its own passwords on the server.
- **Separate from production.** Its own network, bucket and role. The role can only use that bucket, and the server accepts no
  connections.
- Results are private and deleted after 7 days.
- Two sessions on one computer: give each its own `GEEZEE_RUN_FILE`.

## Set up

Once, and again after changing `stack.ts`. It uses the `default` AWS profile, or `GEEZEE_RUNNER_AWS_PROFILE`.

```bash
cd infra/test-runner && npm install
AWS_PROFILE=default npx cdk deploy
```

An idle stack costs nothing apart from a week of stored results. To remove it, empty the bucket and run `npx cdk destroy`.

`npm test` checks the scripts without AWS, and `npm run synth` checks the stack.

## When it is offered

`npm run uat` and `npm run test:e2e` first run [`where-to-run.sh`](where-to-run.sh). It offers this runner when less memory is
available than the run needs, when macOS reports memory pressure, or when swap use has reached three quarters of the
computer's memory. In a terminal it asks. Anywhere else it stops with exit code 3 and says what to ask the user.
`TEST_LOCAL=1` runs here anyway.
