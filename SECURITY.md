# Security — Universal AI Phase 1

## Threat model (Phase 1)

| Asset | Threat | Mitigation in place |
|---|---|---|
| Owner account | Credential stuffing / brute force | PBKDF2-SHA256 100k iters + per-user salt; IP rate limits on `/auth/login` & `/auth/setup`; constant-time compare |
| Session token | Theft via logs | Token shown **once** at setup/login; stored as SHA-256 hash in `sessions`; never logged; `uai_session` is HttpOnly/SameSite=Lax/Secure |
| Session cookie | CSRF | `x-csrf-token` required on all cookie-authenticated mutations (bearer is CSRF-exempt by design) |
| Cross-origin app | Malicious website calling the API | `originGuard`: non-allow-listed `Origin` → 403; CORS reflects allow-list only; without `APP_ORIGIN` the API is effectively same-origin/curl only |
| D1 data | Cross-tenant leakage | `user_id` scoping on every query; no admin bypass path; parameterized prepared statements only |
| AI spend | Budget drain | `assertWithinBudget` hard stop (402) BEFORE any call; $5/mo + $0.50/day seeded; 429 storms prevented by design (single attempt) |
| Level-3 actions | Pre-authorised abuse | `evaluateApproval` always required; settings endpoint rejects Level-3 grants outright; grants are one-shot Level 2 only |
| Provider key | Leakage into APK/bundle | Server-side Wrangler secret only; CI grep check for `AIza…` / `SETUP_TOKEN=…` in bundle & sources |
| Error details | Stack/provider body leakage | Sanitized envelope; provider responses are never echoed; requestId correlation only |
| Headers | Clickjacking/MIME sniffing | nosniff, frame deny, referrer-policy, CSP-equivalent on all responses |

## Secrets inventory (never in git)

`SESSION_SECRET`, `SETUP_TOKEN`, `GEMINI_API_KEY`, `APP_ORIGIN` (non-secret config), plus
`GEMINI_INPUT_PRICE_PER_M_CENTS` / `GEMINI_OUTPUT_PRICE_PER_M_CENTS` (pricing hints, not keys).
See ENVIRONMENT_VARIABLES.md. `.dev.vars` is gitignored; `.dev.vars.example` holds placeholders.

## Authentication flow

1. Owner visits app → `GET /auth/state` → `setupComplete:false` → enters setup token.
2. `POST /auth/setup { setupToken, email, password, name }` → account + `{ session.token (shown once), csrfToken }`; sets cookie; writes `owner.created` to audit log; rate-limited.
3. Android stores bearer token in DataStore (Phase 1) → migrates to EncryptedSharedPreferences (Phase 2).
4. Cookie clients: mutations require `x-csrf-token`. Bearer clients: header only.
5. `POST /auth/logout` → session row deleted; both transports die.

## Logging & audit

Structured JSON lines (`request.completed`, `owner.created`, `request.failed`…) with
`requestId`; **no** tokens, cookies, passwords, or provider bodies. Sensitive events go to
`audit_logs` (`actor`, `action`, `resource`, `ip`, `request_id`) — used by the Activity feed.

## Approval levels

- **Level 1** — read-only (e.g. `read_memory`). Allowed.
- **Level 2** — standard mutations (e.g. `write_memory`, `call_registered_tool`,
  `delete_workspace_data`). Allowed after a one-shot grant via
  `PUT /settings/permissions/:actionId`, or per-invocation approval.
- **Level 3** — money/irreversible/account actions. ALWAYS fresh approval; the settings
  endpoint refuses to create a grant; grants cannot ride Level-2.

## Known limitations (honest)

1. Single owner; no multi-user RBAC yet. Firebase Auth (Phase 2) adds real identity,
   verification, reset flows and session restore.
2. CSRF is custom-header based, not double-submit cookie — equivalent strength for this
   client set; documented.
3. Rate limit buckets live in D1 (`rate_limit_buckets`) — durable, but not multi-region
   consistent (single D1 instance in Phase 1).
4. Security headers lack CSP nonces for HTML (API serves no HTML).
5. No external pen-test yet; dependency audit = `npm ci` + GitHub alerts.
6. `.github/workflows/ci.yml` does not deploy; artifact APK is debug-signed only.
7. Backups are manual (see DEPLOYMENT.md) — no automated PITR on free plan.

## Reporting

Security issues: owner-only private report to the repo owner via GitHub Security tab or the
contact in the repository profile. Do not file public issues with details.
