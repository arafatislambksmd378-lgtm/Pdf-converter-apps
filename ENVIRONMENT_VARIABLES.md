# Environment Variables — Phase 1

Secrets live in exactly one of three places: **Wrangler secrets** (production),
**`.dev.vars`** (local, gitignored), or **GitHub Actions** (CI does not need them — the
worker build and tests are secret-free). Android gets **none** of these.

## Worker secrets (set with `wrangler secret put`)

| Name | Required | Used for | Notes |
|---|---|---|---|
| `SESSION_SECRET` | yes (bearer) | AES-256-GCM sealing of bearer tokens at rest | 32+ random bytes, base64url. Rotating invalidates sealed bearer tokens (cookie sessions unaffected). |
| `SETUP_TOKEN` | yes (bootstrap only) | One-time `POST /auth/setup` | ≥16 random chars. Delete/rotate after owner exists; endpoint closes itself. |
| `GEMINI_API_KEY` | no | Enable live Gemini calls | Without it: provider configured=false, zero network calls, $0 spend. Get a free key at aistudio.google.com. |
| `APP_ORIGIN` | recommended | CORS/origin allow-list | e.g. `https://universal-ai.pages.dev`. Unset = same-origin/curl only (Android unaffected). |

## Worker vars (non-secret, `[vars]` in wrangler.toml)

| Name | Default | Notes |
|---|---|---|
| `ENVIRONMENT` | `production` | `development` enables verbose error hints in dev only |
| `APP_NAME` | `Universal AI` | Surfaced in `/system/config` |
| `LOG_LEVEL` | `info` | `debug` shows more server-side detail (never secrets) |
| `COOKIE_SECURE` | `true` | Set `false` only for local http dev |
| `COOKIE_SAMESITE` | `lax` | `none` requires `COOKIE_SECURE=true` |
| `GEMINI_DEFAULT_MODEL` | `gemini-2.5-flash` | Model id used when configured |
| `GEMINI_INPUT_PRICE_PER_M_CENTS` | `0` | 0 = free tier; set only if owner switches to paid (explicit approval) |
| `GEMINI_OUTPUT_PRICE_PER_M_CENTS` | `0` | Same |

## Local dev (`.dev.vars`) — same names, placeholders in `.dev.vars.example`

`LOCAL_DB_PATH` (dev script only) points at a scratch SQLite file, default
`backend/.dev-data/local.db`. `npm run db:migrate:local` applies migrations to it.

## Android

Zero secrets. `BuildConfig.API_BASE_URL` is a build-time property (`-PAPI_BASE_URL=…`),
not a credential; default is the placeholder `https://REPLACE_WITH_DEPLOYED_WORKER.workers.dev/`.
Debug logging interceptor is only compiled into debug builds.

## CI (GitHub Actions)

No secrets required. Workflows: `ci.yml` (backend verify + Android build/test/lint/APK).
`GITHUB_TOKEN` is used only for checkout and artifact upload. **No** deploy keys,
`WRANGLER_API_TOKEN`, keystores or Firebase credentials exist in the repo.
