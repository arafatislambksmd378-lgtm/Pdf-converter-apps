# Development Roadmap — Universal AI

> What exists is above the line. Everything below is plan, not product.

## Phase 1 — Foundation (THIS BRANCH, implemented & tested)

- [x] Repo structure, Android design system locked to reference (green identity, tokens, shapes, spacing, type)
- [x] 21 screens + More hub as Compose foundations with honest FOUNDATION tags
- [x] Bottom nav Home · Agents · Teams · More; stable routes; state restoration
- [x] Theme (light reference + dark prepared), reusable components, offline Room cache, DataStore session
- [x] Backend: Hono worker, `/api/v1`, auth (setup/login/me/logout), settings, agents (list+templates), dashboard, activity, notifications, roadmap, system status/config, public `/health`
- [x] D1: migration 0001_initial (33 tables, FKs, indexes, idempotency, seeds incl. $5/$0.50 budget)
- [x] Provider layer: Gemini without key = zero calls / honest $0; budget hard stop; integer-cent accounting
- [x] Tests: 131 passing (root) — see IMPLEMENTATION_REPORT.md
- [x] CI: backend verify + migrations + Android unit tests/lint/debug APK artifact
- [ ] Owner: create D1 + deploy (owner action; runbook in DEPLOYMENT.md)

## Phase 2 — Auth, profile, custom agents, real Gemini chat (estimated branch `phase-2`)

- Firebase Auth: register/login/Google/verify/forgot/reset/logout/session restore/deletion (owner provisions Firebase project; keys in Wrangler, never APK)
- Profile system (`GET/PATCH /profile`), `/auth/verify`, `DELETE /auth/account`
- Custom Agent Builder: create/config (Basic/Advanced/Tools), personality presets, tool permission enforcement, duplicate/archive/search/CRUD
- Agent Discovery with honest empty states (Popular/Trending/New)
- Gemini provider live via Wrangler secret (`GEMINI_API_KEY`), availability & limits tracking, NO silent paid fallback
- Agent chat: conversations/messages, bounded context, optional SSE streaming; Room caching of threads; error states
- Phase-2 tables: `users.firebase_uid`, `conversations`, `messages` (+ indices)

## Phase 3 — Teams & orchestration

- Team/TeamMember CRUD (Level 2), workspace canvas data, collaborative chat attribution
- Bounded task engine: durable `tasks`/`task_steps`/`task_events`, D1 + Cron Triggers, checkpoint resume, exponential backoff, retry cap, cancellation, concurrency limits; level-3 pauses for approval
- Activity monitor (live audit feed), notifications sources

## Phase 4 — Workflows, memory, knowledge, tools

- Workflow Builder/Execution end-to-end (workflow_runs/workflow_steps)
- Memory: durable user-scoped memories + attribution; Knowledge Base: R2 blobs + `knowledge_sources` + retrieval (RAG)
- Code Workspace: diff review + approved apply-patches; Tool registry with real permission enforcement

## Phase 5 — Analytics, usage & polish

- Usage analytics wired to real `usage_logs`; budget alerts; approval center workflow; export (CSV/JSON) of own data
- Dark mode polish vs. reference; a11y pass; screenshot tests; performance budget on 3 GB devices

## Phase 6 — Beta & release hardening

- Release signing, Play Console internal testing (owner), crash reporting (free tier), privacy policy, data-export/delete proof, production monitoring
