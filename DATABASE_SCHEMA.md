# Database Schema — D1 (SQLite semantics)

One migration: `backend/migrations/0001_initial.sql` (33 tables: 1 `schema_migrations` + 32
application tables). Never edit a shipped migration — add `0002_*.sql` instead.

## Conventions

- IDs are text, prefixed (`usr_`, `agt_`, `sess_`, `task_`, `aud_`…), generated with
  `crypto.randomUUID`-equivalents / 32-byte random values.
- Money is **integer cents**. Tokens are integers. No floats.
- Timestamps are ISO-8601 UTC text; `created_at` defaults to `datetime('now')`.
- Ownership: every user-scoped table carries `user_id` referencing `users(id)`
  `ON DELETE CASCADE`. Services filter by it on every query — there is no unscoped read path.
- Enum-like columns are enforced with `CHECK` constraints (e.g. `tasks.status`,
  `budget_limits`, approval levels).
- Hot paths are indexed (28 indexes): `usage_logs(user_id, created_at)`,
  `audit_logs(user_id, created_at)`, `tasks(user_id, status)`, `sessions(token_hash)`,
  `rate_limit_buckets(key, window_start)`, `conversations(user_id, updated_at)`, etc.
- Idempotency & integrity: `tasks.idempotency_key` is `UNIQUE`; `approvals.expires_at` is
  `NOT NULL`; `conversations` enforces XOR null-ness of `agent_id`/`team_id`.
- `agent_versions` stores immutable config snapshots per agent (rollback source of truth).
- `memory_links` is the many-to-many join between `memories` and conversations/agents/teams.
- Money seed: `budget_limits` inserts **$5.00/month, $0.50/day, 80% warning, hard stop** —
  matches the free-first mandate; the app cannot spend what the provider never calls.
- `model_providers` seed inserts Gemini as **disabled** (enabled=0) until the owner sets a key.

## Table groups

| Group | Tables |
|---|---|
| Identity & settings | users, user_settings, sessions, system_settings |
| Money & metering | budget_limits, usage_logs, rate_limit_buckets |
| Governance | audit_logs, approvals, notifications |
| Agents | agents, agent_versions |
| Teams & work | teams, team_members, projects |
| Conversations | conversations, messages |
| Tasks & execution | tasks, task_steps, task_events, workflows, workflow_runs, workflow_steps |
| Memory & knowledge | memories, memory_links, knowledge_sources |
| Tools & integrations | tool_registry, integrations, model_providers, model_configs |
| Files | files |

## Migration testing

`backend/test/migrations.test.ts` applies `0001_initial.sql` to a scratch SQLite file and
asserts: all 33 tables exist; `schema_migrations` bookkeeping; `usage_logs` (not the legacy
`usage_records`); tasks idempotency uniqueness; approval `expires_at NOT NULL`; conversation
XOR check; agent_versions presence; memory_links join. Local apply:
`npm run db:migrate:local`. Production: `npx wrangler d1 migrations apply universal-ai-db --remote`.

## Backup & recovery (Phase 1 scope)

- D1 point-in-time recovery is a Cloudflare control-plane feature (paid). Phase 1 free-tier
  backup = scheduled `sqlite3 .dump` via a CI job or owner runbook against a local export,
  plus `wrangler d1 export` where available. See DEPLOYMENT.md.
- Never test restores on the live DB; always a scratch `LOCAL_DB_PATH`.
- R2 objects (Phase 4) are versioned by key naming (`owner/<uid>/<uuid>`) — no overwrite;
  deletion is explicit and audited.

## Safe evolution rules

1. New table/column → new migration file; never mutate `0001_initial.sql`.
2. Nullable or defaulted columns only in `ALTER TABLE ADD COLUMN`.
3. Data backfills run in the migration file inside a transaction, logged to `audit_logs`.
4. Every migration ships with a test that fails on the old schema.
