# API Specification — Phase 1

Base URL (production): `https://universal-ai-api.<account>.workers.dev` — placeholder until
owner deploys; configure in Android via `-PAPI_BASE_URL=` at build time.
All paths versioned under `/api/v1`. Content type is always `application/json; charset=utf-8`.

## Envelopes

Success responses are route-shaped documents (see each route). Errors are always:

```json
{ "error": { "code": "bad_request", "message": "Some fields are invalid",
             "details": [ { "path": "email", "message": "Invalid email" } ],
             "requestId": "b2930b4a-…" } }
```

`x-request-id` response header echoes the id; include it in bug reports.

| HTTP | Code | Meaning |
|---|---|---|
| 400 | bad_request | Validation failed / unknown enum |
| 401 | unauthorized | No/invalid session; setup or login required |
| 402 | budget_exceeded | AI spend hard stop (Level-2+ callers only — no AI calls in Phase 1) |
| 403 | forbidden | CSRF missing, origin not allow-listed, or setup token wrong |
| 404 | not_found | Unknown route |
| 409 | setup_complete / conflict | Owner already exists / duplicate |
| 429 | rate_limited | IP or user bucket exhausted; see `retry-after` |
| 5xx | internal_error | Sanitized; details only in server logs with `x-request-id` |

## Public (no session)

### `GET /health`
Liveness. `200` (`status: ok`) or `503` (`degraded`) when D1 is down.
```json
{ "status":"ok","version":"0.1.0","environment":"development","time":"…",
  "checks":{"database":{"ok":true,"latencyMs":1,"migrationsApplied":1}},
  "features":{"ai":false,"knowledge":false,"workflows":false,"teams":false} }
```

### `GET /api/v1`
Index: name, version, and the list of mounted endpoints.

### `GET /api/v1/health` (alias), `GET /api/v1/system/status`, `GET /api/v1/system/config`
- `status`: service + AI availability. Without `GEMINI_API_KEY`: `"ai":{"availability":"unknown","configured":false, …}` — **no network call is made**. With a key: live `listModels()` probe, 4 s timeout → `available` / `quota_exhausted` / `provider_auth` / `model_unavailable`.
- `config`: static, non-secret knobs (name, version, features, limits in cents). Never includes secrets.

### `GET /api/v1/auth/state`
`{ "setupComplete": false, "authenticated": false }` — drives the first-run flow.

### `POST /api/v1/auth/setup` (rate-limited by IP)
First-owner bootstrap. Body `{ setupToken, email, password, name }`. `201` → `{ user, session:{ token, csrfToken, expiresAt }, setupComplete:true }`. `SESSION_SECRET` must be set or bearer issuance is refused. After an owner exists: `409`.

### `POST /api/v1/auth/login` (rate-limited by IP)
`{ email, password }` → `200` with user + `{ session:{ token, csrfToken, expiresAt } }`. Sets the `uai_session` cookie too.

## Session-required

Cookie (`uai_session`) or `Authorization: Bearer <token>`. Mutations via cookie additionally
require `x-csrf-token: <csrfToken>`; Bearer mutations are CSRF-exempt.

### `GET /api/v1/auth/me` → `{ user, session:{ csrfToken, expiresAt }, environment, setupComplete }`
### `POST /api/v1/auth/logout` → `204`; revokes the presented session server-side
### `GET /api/v1/dashboard/summary`
```json
{ "generatedAt":"…", "agents":{"total":0,"note":"No custom agents yet. …"},
  "teams":{"total":0,"note":"…Phase 3."}, "tasks":{"running":0,"queued":0,"note":"…"},
  "approvals":{"pending":0,"note":"…"}, "memory":{"items":0,"note":"…"},
  "aiUsage":{"monthlyLimitCents":400,"dailyLimitCents":40,"warningThresholdPct":80,
             "monthToDateCents":0,"todayCents":0,"remainingCents":400,"utilizationPct":0,
             "mode":"normal","monthToDateRequests":0,"providerConfigured":false,"note":"GEMINI_API_KEY is not set…"},
  "activity":[ {"id":"aud_…","createdAt":"…","action":"owner.created","…"} ] }
```
All counts are real SQL `COUNT`s; zeros are honest.

### `GET /api/v1/activity` → `{ "items": [ …audit_logs… ] }` (latest first, owner-scoped)
### `GET /api/v1/notifications` → `{ "items": [] }` (empty by design; sources arrive in Phase 2+)
### `GET /api/v1/settings`
Owner preferences + budget + permission grants + roadmap summary (honest `in_progress` for Phase 1).

### `PUT /api/v1/settings/budget` (CSRF + user rate limit)
Body `{ monthlyLimitCents, dailyLimitCents, warningThresholdPct }` (validated ranges) → `{ budget }`.

### `PUT /api/v1/settings/permissions/:actionId` (CSRF + user rate limit)
Body `{ enabled: boolean }`. Only **Level 2** actions accept grants. Level 1 → `400` (read-only);
Level 3 → `400` (always fresh approval — never pre-authorisable).

### `GET /api/v1/agents` → `{ "items": [ … ], "total": n }` (`?limit&offset`, user-scoped; Phase 1 seeds none)
### `GET /api/v1/agents/templates` → `{ "templates": [ …8 starter templates… ] }` (suggestions only, `provider_default` model hint)
### `GET /api/v1/roadmap` → `{ "phases": [ …6 phases, Phase 1 in_progress… ] }`

## Rate limiting

IP buckets for public endpoints; user buckets for authenticated mutations
(`settings_budget` 20/min, `settings_permission` 30/min, `auth_login` and `auth_setup` IP-limited).
Exceeded → `429 rate_limited` + `retry-after`.

## Versioning

`/api/v1` prefix everywhere; additive changes only within v1; breaking changes ship `/api/v2`.
