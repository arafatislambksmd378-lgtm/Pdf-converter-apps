# Deployment — Phase 1

Nothing deploys automatically. Phase 1 ships source + CI artifacts only; every production
action below is an explicit, owner-approved manual step.

## Prerequisites (owner)

1. Cloudflare account (free plan is enough for D1 + Workers static usage).
2. `npm install -g wrangler` (or use `npx wrangler`).
3. Decide the Android→API base URL (workers.dev subdomain or custom domain).

## Backend: first deploy

```bash
cd backend
npx wrangler login                                  # browser OAuth, owner account
npx wrangler d1 create universal-ai-db              # → copy the database_id
# edit wrangler.toml: database_id = "<id>", replace nothing else
npx wrangler d1 migrations apply universal-ai-db --remote
npx wrangler secret put SESSION_SECRET              # 32+ random bytes base64url
npx wrangler secret put SETUP_TOKEN                 # one-time bootstrap (16+ chars)
npx wrangler secret put APP_ORIGIN                  # optional; your web origin
npx wrangler deploy                                 # → https://universal-ai-api.<acct>.workers.dev
curl https://universal-ai-api.<acct>.workers.dev/health   # expect {"status":"ok", …}
```

Bootstrap the owner from the app (or curl) — `POST /api/v1/auth/setup` with the setup token.
Then **rotate `SETUP_TOKEN` out** (re-run `wrangler secret put SETUP_TOKEN` with a fresh
value nobody uses) or rely on the self-closing endpoint.

## Android: build & install

CI (push any branch) builds `universal-ai-debug-apk-<sha>` — download from the Actions run
and install on your phone (enable unknown sources for one install). Local alternative:
Android Studio → Run. For a release APK, signing is required first (keystore stays
off-machine; Phase 2+ decision).

Point the app at your worker at build time:
`./gradlew :app:assembleDebug -PAPI_BASE_URL=https://universal-ai-api.<acct>.workers.dev/`

## Environments

| Env | Worker | D1 | Notes |
|---|---|---|---|
| local dev | `npm run dev` (Node adapter) | scratch SQLite (`LOCAL_DB_PATH`) | auto-applies 0001_initial |
| staging | `wrangler deploy --env staging` (not configured yet) | separate D1 | Phase 2 decision |
| production | `wrangler deploy` | `universal-ai-db` | owner-approved only |

## Rollback

- Worker: `npx wrangler rollback` (or re-deploy previous git tag via CI artifact).
- DB: **never** destructive. Restore = create a scratch D1, restore the last export into it,
  dry-run migrations, then swap `database_id` — requires owner approval.
- Android: uninstall/reinstall previous APK artifact (sideload).

## Backup & recovery (free-tier)

Manual runbook, recommended weekly until Phase 2 automates it:

```bash
npx wrangler d1 export universal-ai-db --output backup-$(date +%F).sql   # or sqlite .dump locally
# store in a private drive; verify by importing into a scratch sqlite file and running
# `npm run db:migrate:local` against it
```

R2 (Phase 4): bucket versioning via object keys; deletion is explicit + audited.

## Free-tier limits to respect

Workers 100k req/day · D1 5 GB storage + 5M reads/day · R2 10 GB + free egress (Phase 4) ·
GitHub Actions 2,000 min/month (private repos) · Gemini free tier as shown in AI Studio
(currently ~20 req/day Flash, ~500 Flash-Lite — volatile; verify before relying on it).

## What is deliberately absent

No `deploy.yml`, no Play Store upload, no Cloudflare Pages job, no paid services — these
require your explicit go-ahead. CI produces artifacts; you decide what goes live.
