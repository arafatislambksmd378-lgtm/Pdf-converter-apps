# Universal AI — Agent Builder & Workspace

A native Android app and Cloudflare Workers backend for building, running and governing
personal AI agents. Phase 1 delivers the **foundation**: a real, reusable design system and
all 21 screens in Compose, a hardened TypeScript/Hono API on Workers with D1, an initial
migration with the full target schema, CI that builds and tests everything, and honest
"foundation vs. functional" labelling throughout.

> **Phase status:** Phase 1 (foundation) only. Nothing on this branch talks to a live AI
> provider until a server-side `GEMINI_API_KEY` is configured. See
> [IMPLEMENTATION_REPORT.md](IMPLEMENTATION_REPORT.md) for what is real, what is scaffolded,
> and what is planned.

## Repository layout

```
├── android/             Native Android app (Kotlin, Jetpack Compose, Material 3)
├── backend/             Cloudflare Worker API (TypeScript, Hono, D1, R2-ready)
├── packages/core/       Shared types, permissions, budget math, costs, templates
├── docs/                Deep-dive docs (see below)
└── .github/workflows/   CI: Android build/test/lint + backend verify (no deploy)
```

## Quick start

```bash
# Backend (Node ≥ 22.5)
npm install
npm run verify                 # typecheck + tests + worker build
cp backend/.dev.vars.example backend/.dev.vars   # fill in SETUP_TOKEN etc.
npm run db:migrate:local       # apply migrations to a local SQLite file
npm run dev --workspace @universal-ai/api          # http://127.0.0.1:8787

# Android: open android/ in Android Studio, or let CI build it.
# Build a debug APK in CI: push any branch — see Actions.
```

## Documentation

| Document | What it covers |
|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | System overview, boundaries, data flow |
| [ANDROID_ARCHITECTURE.md](ANDROID_ARCHITECTURE.md) | Modules, design system, navigation, offline strategy |
| [BACKEND_ARCHITECTURE.md](BACKEND_ARCHITECTURE.md) | Worker layout, middleware, providers, execution model |
| [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) | D1 schema, migration 0001_initial, ownership rules |
| [API_SPECIFICATION.md](API_SPECIFICATION.md) | Every route, envelope, auth, error codes |
| [SECURITY.md](SECURITY.md) | Threat model, secrets, CSRF, rate limits, audit |
| [DEVELOPMENT_ROADMAP.md](DEVELOPMENT_ROADMAP.md) | Phases 1–6 |
| [DEPLOYMENT.md](DEPLOYMENT.md) | Local, staging, production deploy steps |
| [ENVIRONMENT_VARIABLES.md](ENVIRONMENT_VARIABLES.md) | Every env var/secret, where it lives |
| [IMPLEMENTATION_REPORT.md](IMPLEMENTATION_REPORT.md) | Honest Phase 1 report: tests, limits, gaps |

## Non-negotiables

- Android is the only client. No WebView, no hybrid shell.
- Secrets are server-side only (Wrangler secrets). Never in the APK.
- Free-first: Cloudflare Workers/D1/R2/Cron, GitHub Actions. No paid tier is enabled silently.
- Level-3 actions always require a fresh approval — never pre-authorisable.
- Nothing is "done" without tests that actually ran.
