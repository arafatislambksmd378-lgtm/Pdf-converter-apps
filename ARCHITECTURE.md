# Architecture — Universal AI (Phase 1)

## One-paragraph overview

Universal AI is a native Android client talking HTTPS to a single Cloudflare Worker. The
Worker serves a versioned JSON API (`/api/v1/…`), enforces auth/CSRF/rate limits, and owns
all persistence in D1 (SQLite semantics). Files and knowledge blobs are reserved for R2.
The Android app renders a reference-locked Compose UI, caches responses in Room, and keeps
only session state in DataStore. Shared, platform-neutral logic (types, permissions, budget
and cost math, catalog templates) lives in `packages/core` consumed by both the Worker and
its tests.

```
┌────────────────────────────────┐
│ Android app (Kotlin/Compose)   │
│  UI → ViewModel → Repository   │
│    Room cache · DataStore      │
└──────────────┬─────────────────┘
               │ HTTPS (Bearer uai_session, JSON envelope)
┌──────────────▼─────────────────┐
│ Cloudflare Worker (Hono)       │
│  requestContext → security     │
│  headers → originGuard → CORS  │
│  → routes (/api/v1/*)          │
│  → providers (Gemini, no key   │
│    = zero calls, honest $0)    │
└──────────────┬─────────────────┘
               │
        ┌──────▼───────┐   ┌────────────┐
        │ D1 (SQLite)  │   │ R2 (Phase 4)│
        │ 33 tables    │   │ files/blobs  │
        └──────────────┘   └────────────┘
```

## Boundaries and rules

1. **The Worker is the only privileged component.** It holds secrets (`GEMINI_API_KEY`,
   `SESSION_SECRET`, `SETUP_TOKEN`). The APK holds none.
2. **Ownership is enforced per query.** Every user-scoped table carries `user_id`; services
   filter `WHERE user_id = ?` everywhere. There is no admin bypass path in Phase 1.
3. **Envelope everywhere.** Success: `{ … }` route-shaped document (e.g. dashboard summary).
   Error: `{ error: { code, message, details?, requestId } }` — never stack traces, never
   provider bodies (they are logged server-side with the request id).
4. **Fail honest, not fake.** Without a `GEMINI_API_KEY` the AI provider makes no network
   call and reports `availability: 'unknown'`/`providerConfigured: false`; spend shows $0.
   Empty states in the app say "Phase 2"/"Phase 3" out loud instead of inventing data.
5. **Bounded execution.** No AI generation happens inside an HTTP request. Phase 3/4 run
   AI as resumable, checkpointed jobs (`tasks` → `task_steps` → `task_events`), advanced by
   Cron Triggers within Workers limits. Nothing in Phase 1 claims otherwise.
6. **Free-first.** Workers + D1 + (later) R2 + Cron Triggers. Cloudflare Queues is not on
   the free plan and is deliberately not used.

## Request lifecycle

1. `requestContext` assigns `x-request-id` and starts the structured logger.
2. `securityHeaders` sets CSP/no-sniff/frame-deny/HSTS-style headers; `originGuard`
   rejects cross-origin calls when `APP_ORIGIN` is not allow-listed (curl without an
   `Origin` header is treated as same-origin); `cors` reflects the allow-listed origin
   only.
3. Route handler runs Zod validation → auth (`requireAuth`: cookie `uai_session` or
   `Authorization: Bearer`) → ownership-scoped SQL → response.
4. Cookie-authenticated writes additionally require the `x-csrf-token` header.
   Bearer-authenticated writes skip CSRF (token is not ambient authority).
5. `onError`/`AppError` map to the standard error envelope; rate limits return `429`
   with `retry-after`.

## What Phase 1 is not

- Not a shipped AI product. No provider call is made without a server-side key.
- Not a multi-user system. One owner; Firebase Auth arrives in Phase 2.
- Not a workflow runner. Execution tables exist; the engine is Phase 3/4.
- Not an APK you install blindly — CI builds it; owner installs from the artifact.
