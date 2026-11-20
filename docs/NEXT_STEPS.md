# microPass after v0.1 — implementation plan

The v0.1 deployment loop is complete. This plan keeps the single trusted host
boundary while making ordinary failures recoverable and visible in React.

## Milestone 1 — Reproducible current demo and honest docs

**Status:** Complete on 2026-11-20.

- [x] Update the demo to use the optional stable Caddy URL and the local
  PostgreSQL port override when another service owns 5432.
- [x] Mark the old MVP specification as historical and point readers to the
  current architecture and this plan.
- [x] Verify the packaged frontend, PostgreSQL migration, API, queue, and sample
  deployment together.

**Done when:** A fresh checkout can follow README and the demo without relying
on an old port or an obsolete feature description.

## Milestone 2 — Durable deployment requests and visible queue state

**Status:** Complete on 2026-11-20.

- [x] Store the deployment and an outbox event in one PostgreSQL transaction.
- [x] Publish pending events with RabbitMQ publisher confirms and retry after
  broker failure or restart. Keep the existing atomic `QUEUED → CLONING` claim
  so duplicate delivery remains safe.
- [x] Keep queued deployments queued during startup recovery; cancel only work
  that had actually started and was interrupted.
- [x] In React, distinguish “waiting for broker” from “accepted by broker” and
  explain that a deployment will continue automatically when RabbitMQ returns.
- [x] Test transaction rollback, broker failure/retry, duplicate delivery,
  cancellation before publication, and restart recovery with PostgreSQL.

**Done when:** A deployment request cannot be stranded by a crash between the
database write and RabbitMQ publication. The UI tells the user why a request is
waiting. `202 Accepted` means the request was durably stored, even if the broker
is temporarily unavailable.

## Milestone 3 — Runtime and route reconciliation

**Status:** Complete for containers recorded in the database on 2026-11-20.

- [x] On startup, compare active app records with Docker runtime state. Clear
  missing containers, update the owning deployment, and remove their routes.
- [x] Clean up interrupted candidate containers without removing a previously
  healthy active container.
- [x] Make reconciliation outcomes visible in deployment history and the React
  dashboard, with a clear action to redeploy.
- [x] Test a missing active container, a failed candidate, and a healthy old
  container surviving an interrupted replacement.

**Done when:** After a restart the database, dashboard, and Caddy agree about
which apps are running, or identify a recoverable failure honestly.

The current check covers containers referenced by deployment/app records. A
container created just before a crash but never saved to the database may still
need a later Docker-label-based orphan sweep. Docker inspection failures leave
the database record intact for a later check.

## Milestone 4 — Product use on one trusted machine

- [ ] Add per-app environment configuration with a clear distinction between
  ordinary variables and secrets. Design secret storage before accepting secrets.
- [ ] Make runtime container logs available separately from deployment build logs.
- [x] Show deployment history and earlier recovery notes in React, with links to
  each run's logs.
- [ ] Improve React for future configuration editing and runtime logs, with
  useful validation, empty, error, and loading states.
- [ ] Run a real app repeatedly for a week and record operational friction.

**Done when:** An app needing basic configuration can be deployed and diagnosed
without dropping to the terminal. Features should respond to observed use.

## Later decision — remote access

The current service assumes trusted repositories and a trusted local user.
Before exposing its control API to another user or the public internet, design
authentication, authorization, TLS, secret handling, and Docker daemon access as
one explicit security milestone. Do not treat the Caddy `.localhost` route as
public ingress.

## Working rhythm

Keep each milestone in small commits: migration/model, publisher/recovery,
API/frontend, tests/docs. Run frontend build and backend tests after changes;
use a PostgreSQL/RabbitMQ/Docker smoke test before calling a milestone complete.

## Verification on 2026-11-20

- `./scripts/build-all.sh`: passed; React type-check/build, 33 backend tests,
  Flyway V1–V3 in PostgreSQL Testcontainers, and a packaged React entry point.
- Live packaged app: dashboard HTTP 200; an older stopped sample container was
  detected and its saved runtime state corrected.
- RabbitMQ outage: `POST /api/apps/1/deploy` returned 202, the API changed from
  `PENDING` to `RETRYING`, and the same request became `HEALTHY` after the broker
  restarted; the Caddy URL returned HTTP 200.
- JVM restart with broker down: the queued request survived restart and
  completed when RabbitMQ returned; the stable URL again returned HTTP 200.
- React history view: frontend type-check and production build passed after the
  history dialog was added; its API uses the existing deployment-history route.
