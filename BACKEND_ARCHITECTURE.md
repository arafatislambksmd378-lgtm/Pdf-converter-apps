# Backend Architecture — Phase 1

TypeScript, Hono 4, deployed as a single Cloudflare Worker (`universal-ai-api`). D1 (SQLite)
is the only required binding; R2 is reserved for Phase 4. Shared logic lives in
`packages/core` (`@universal-ai/core`) and never depends on Workers-specific APIs.

## Module map (`backend/src/`)

```
index.ts                Worker entry — export default { fetch } (no cron triggers yet)
app.ts                  App factory: middleware chain, /api/v1 mounting, error envelope
env.ts                  Bindings & env typing (DB, secrets, GEMINI_*)
version.ts              APP_VERSION, API_V1_PREFIX
middleware/   requestContext (x-request-id, logger) · security (headers, originGuard, CORS)
              auth (requireAuth: cookie uai_session | Bearer) · rateLimit
lib/          errors (AppError) · validation (Zod schemas) · crypto (AES-GCM token sealing)
db/           settings.ts · audit.ts · d1 helper
providers/    types.ts · gemini.ts (header key, budget guard, typed errors) · index.ts
services/     dashboard.service · integrations.service · settings.service
routes/       health, system, auth, dashboard, activity, settings, agents, roadmap,
              notifications
dev/          server.ts (Node adapter for local dev) · d1-sqlite.mjs (apply migrations locally)
migrations/   0001_initial.sql (single source of truth for schema)
```

## Middleware order (`app.ts`)

`requestContext` → `securityHeaders` → `originGuard` → `cors` → routes → `notFound`/`onError`.
CORS is allow-list only (`APP_ORIGIN`); requests without an `Origin` header (curl, same-origin
web, Android) pass. Preflight `OPTIONS` returns 204.

## Auth model (Phase 1)

- `uai_session` HttpOnly cookie (SameSite=Lax, Secure in prod, 30-day expiry) and/or
  `Authorization: Bearer <token>` for non-browser clients.
- `requireAuth` accepts either; cookie sessions additionally require `x-csrf-token` on
  state-changing requests. Bearer tokens skip CSRF (not ambient authority).
- Passwords: PBKDF2-SHA256 (100k iters, per-user salt). Session tokens: 32 random bytes,
  stored as SHA-256 hashes in `sessions`; bearer tokens are also sealed with AES-256-GCM
  (`SESSION_SECRET`) at rest — never logged, only shown once at setup/login.
- Bootstrap: first-run `POST /api/v1/auth/setup` guarded by one-time `SETUP_TOKEN`; closes
  permanently once an owner exists. `SESSION_SECRET` is required for bearer issuance.

## Provider layer (honest by construction)

`providers/gemini.ts` calls `GET https://generativelanguage.googleapis.com/v1beta/models`
(listModels) and `POST .../generateContent` with the key in the `x-goog-api-key` header.
There is **no** fallback, router, or silent paid upgrade: if `GEMINI_API_KEY` is unset the
provider never performs a network call; `/api/v1/system/status` reports
`availability: 'unknown'` and the dashboard reports `providerConfigured: false`, $0 spend.
429 → `quota_exhausted` (single attempt, no retry storm); 403 → `provider_auth`; 404 →
`model_unavailable`. `assertWithinBudget` is a hard stop before any request; `recordUsage`
writes integer-cent accounting to `usage_logs` even at $0 (tokens counted).

## Budget enforcement

`budget_limits` seeds $5.00/month and $0.50/day with 80% warning. `assertWithinBudget`
checks month-to-date + estimate and day-to-date + estimate against the limits before any AI
call; breach → `budget_exceeded` (HTTP 402). Approvals cannot override Level-3; Level-2
one-shot grants expire.

## Execution architecture (documented, NOT built yet)

Phase 3+ runs AI work as D1-backed resumable jobs:
`tasks` (idempotency_key UNIQUE, status, attempts, max_attempts) → `task_steps` (checkpoint,
position, status) → `task_events` (append-only audit) → `workflow_runs`/`workflow_steps`.
Cron Triggers (`*/1 * * * *`) advance at most N steps per invocation within the 50 ms CPU /
30 s wall budget; each step persists its checkpoint before yielding. Retries use exponential
backoff with jitter, capped (`max_attempts`, default 3); cancellation is a status flip the
worker observes between steps. Level-3 steps pause in `approval_required` and are never
auto-approved. Workers + D1 + Cron stay inside free-plan limits; Cloudflare Queues is not
used (not free). Nothing of this is functional in Phase 1 — the tables and tests exist.

## Local development

`npm run dev --workspace @universal-ai/api` runs the real app on Node via `@hono/node-server`
(`dev/server.ts`) backed by a local SQLite file (`LOCAL_DB_PATH`) so `c.env.DB` behaves like
D1. Migrations are applied by the same runner (`scripts/migrate-local.mjs`).

## Phase 1 surface (all implemented & tested)

`GET /health` · `GET /api/v1/health` · `GET /api/v1` · `GET /api/v1/system/status` ·
`GET /api/v1/system/config` · `GET /api/v1/auth/state` · `POST /api/v1/auth/setup` ·
`POST /api/v1/auth/login` · `GET /api/v1/auth/me` · `POST /api/v1/auth/logout` ·
`GET /api/v1/dashboard/summary` · `GET /api/v1/activity` · `GET /api/v1/notifications` ·
`GET /api/v1/settings` · `PUT /api/v1/settings/budget` ·
`PUT /api/v1/settings/permissions/:actionId` · `GET /api/v1/agents` ·
`GET /api/v1/agents/templates` · `GET /api/v1/roadmap`
