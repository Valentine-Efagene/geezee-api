# Looking things up from Claude — API e2e report

The owner connects Claude, which can then read the whole shop and change nothing. The owner decides whether it sees contact details, and can end it at any time.

_Written by [`ClaudeConnectorE2eTest.java`](./ClaudeConnectorE2eTest.java) on every run. Do not edit by hand: change the test and re-run._

## Last run status

| Field | Value |
| ----- | ----- |
| **Result** | ✅ **PASS** (12 of 12 steps) |
| **Date** | 2027-01-02 |
| **Duration** | 815 ms |
| **Command** | `npm run test:e2e -- ClaudeConnectorE2eTest` |
| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |

**Legend:** ✅ passed · ❌ failed · ⏳ not run

## Journey flow

```mermaid
flowchart TD
    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b
    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d
    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f

    S1["✅ 1 It is off until the owner turns it on, and only the owner can"]:::pass
    S2["✅ 2 Claude finds where to sign in, and nothing else can register"]:::pass
    S3["✅ 3 Only the owner can approve, once, and the code works once for whoever asked"]:::pass
    S4["✅ 4 Claude's token opens nothing else, and the dashboard's token does not open Claude's address"]:::pass
    S5["✅ 5 Claude is told what it can do, and every tool is marked read-only"]:::pass
    S6["✅ 6 Every tool answers in an empty shop"]:::pass
    S7["✅ 7 Orders, money and customers match what was bought and paid"]:::pass
    S8["✅ 8 Contact details stay hidden until the owner shares them, and secrets always do"]:::pass
    S9["✅ 9 Anything a tool does not understand is refused with the reason"]:::pass
    S10["✅ 10 The database itself refuses to change anything during a lookup"]:::pass
    S11["✅ 11 Tokens are renewed, and an old one used again ends the connection"]:::pass
    S12["✅ 12 Disconnecting, turning it off or signing out everywhere ends access at once"]:::pass

    S1 --> S2 --> S3 --> S4 --> S5 --> S6 --> S7 --> S8 --> S9 --> S10 --> S11 --> S12
```

## Per-step checklist

| # | Step | Result | Time | Requests |
| --- | ---- | ------ | ---- | -------- |
| 1 | It is off until the owner turns it on, and only the owner can | ✅ | 136 ms | `POST /auth/sign-up → 201`<br/>`POST /auth/confirm-email → 200`<br/>`POST /me/second-factor/setup → 200`<br/>`POST /me/second-factor/enable → 200`<br/>`GET /.well-known/oauth-protected-resource/mcp → 404`<br/>`GET /.well-known/oauth-authorization-server → 404`<br/>`POST /mcp → 404`<br/>`GET /admin/claude → 401`<br/>`PUT /admin/claude → 403`<br/>`PUT /admin/claude → 200`<br/>`GET /admin/claude → 200` |
| 2 | Claude finds where to sign in, and nothing else can register | ✅ | 15 ms | `GET /.well-known/oauth-protected-resource/mcp → 200`<br/>`GET /.well-known/oauth-authorization-server → 200`<br/>`POST /connectors/claude/oauth/register → 201`<br/>`POST /connectors/claude/oauth/register → 400` |
| 3 | Only the owner can approve, once, and the code works once for whoever asked | ✅ | 83 ms | `GET /admin/claude/requests/{id} → 401`<br/>`POST /auth/token → 200`<br/>`POST /admin/claude/requests/{id}/decision → 403`<br/>`GET /admin/claude/requests/{id} → 200`<br/>`POST /admin/claude/requests/{id}/decision → 200`<br/>`POST /admin/claude/requests/{id}/decision → 404`<br/>`POST /mcp → 200`<br/>`POST /mcp → 401` |
| 4 | Claude's token opens nothing else, and the dashboard's token does not open Claude's address | ✅ | 4 ms | `GET /admin/orders → 401`<br/>`GET /admin/dashboard → 401`<br/>`GET /me → 401`<br/>`GET /orders/mine → 401`<br/>`GET /admin/claude → 401`<br/>`POST /mcp → 401`<br/>`GET /mcp → 405` |
| 5 | Claude is told what it can do, and every tool is marked read-only | ✅ | 9 ms | `POST /mcp → 200`<br/>`POST /mcp → 202`<br/>`POST /mcp → 400` |
| 6 | Every tool answers in an empty shop | ✅ | 117 ms | `POST /mcp → 200` |
| 7 | Orders, money and customers match what was bought and paid | ✅ | 168 ms | `POST /admin/products → 201`<br/>`POST /admin/payment-plans → 201`<br/>`POST /checkout → 201`<br/>`POST /orders/{id}/payment → 201`<br/>`POST /webhooks/paystack → 200`<br/>`POST /mcp → 200`<br/>`GET /admin/finance/summary → 200` |
| 8 | Contact details stay hidden until the owner shares them, and secrets always do | ✅ | 163 ms | `POST /orders/{id}/payment → 404`<br/>`POST /mcp → 200`<br/>`PUT /admin/claude → 200` |
| 9 | Anything a tool does not understand is refused with the reason | ✅ | 10 ms | `POST /mcp → 200` |
| 10 | The database itself refuses to change anything during a lookup | ✅ | 2 ms | — |
| 11 | Tokens are renewed, and an old one used again ends the connection | ✅ | 9 ms | `POST /mcp → 401`<br/>`POST /mcp → 200` |
| 12 | Disconnecting, turning it off or signing out everywhere ends access at once | ✅ | 19 ms | `POST /admin/claude/requests/{id}/decision → 200`<br/>`GET /admin/claude → 200`<br/>`DELETE /admin/claude/connections/{id} → 204`<br/>`POST /mcp → 401`<br/>`PUT /admin/claude → 200`<br/>`POST /mcp → 404`<br/>`POST /mcp → 200`<br/>`POST /me/sign-out-everywhere → 204` |
