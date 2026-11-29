# Android Architecture — Phase 1

Native Kotlin + Jetpack Compose. Single `:app` module (kept small deliberately: one module
builds fast and is easy to navigate from a phone-only workflow).

## Layout

```
android/app/src/main/java/com/universalai/agentbuilder/
├── UniversalAiApp.kt            Application + Koin start
├── MainActivity.kt              Single activity, edge-to-edge Scaffold + UaNavHost
├── di/AppModules.kt             Koin: network, local db, repositories, viewmodels
├── data/
│   ├── remote/                  ApiService (Retrofit), ApiClient (OkHttp), dto/
│   ├── local/                   CacheDatabase (Room: cached_responses), SessionStore (DataStore)
│   └── repository/              DashboardRepository (cache → network refresh)
├── viewmodel/HomeViewModel.kt   Home UI state (loading/live/cached/error)
└── ui/
    ├── theme/                   Color.kt (locked tokens), Type.kt, Shape.kt, Theme.kt (dark prepared)
    ├── components/              Buttons, Cards (stat/status/avatar), Inputs, Chrome (top bar), UaBottomBar
    ├── navigation/              Routes.kt (stable keys) + UaNavHost.kt (all destinations)
    └── screens/                 21 screens + MoreHubScreen + shared FoundationScreen
```

## Design system (before screens, by rule)

Reference-image lock — these exact values, no substitutions:

| Token | Value | Token | Value |
|---|---|---|---|
| Primary | `#168B35` | Main text | `#18251B` |
| Deep green | `#086D27` | Secondary text | `#718074` |
| Light green | `#E9F7E8` | Border | `#E3EAE1` |
| Soft yellow | `#FFF6C9` | Background | `#F8FBF5` |
| Surface | `#FFFFFF` | | |

Centralized in `ui/theme/Color.kt`; typography/spacing/shapes/elevation/icon sizes centralized
in `Type.kt`, `Shape.kt` (`Dimens`). Every screen composes only these tokens and the shared
components — no screen re-declares colors. Bottom nav is exactly Home · Agents · Teams · More.

Component inventory (all implemented, reused across screens):
`UaPrimaryButton`, `UaSecondaryButton`, `UaDangerButton`, `UaIconButton`, `UaCard`,
`UaStatCard`, `UaStatusChip`, `UaAvatar`, `UaFoundationTag`, `UaEmptyState`, `UaErrorState`,
`UaSearchBar`, `UaTextField`, `UaSectionHeader`, `UaTopAppBar`, `UaNotificationBell`,
`UaBottomBar`.

## Navigation

Stable route keys (`Routes`); bottom tabs use `launchSingleTop` + `saveState`/`restoreState`.
`NavHost` registers every Phase-1 destination (22 total). Detail destinations take no
arguments yet — Phase 2 introduces typed arguments (agentId, teamId) with the same keys.

## Offline strategy

- `SessionStore` (DataStore) holds the session token + CSRF token + display name.
  Phase 2 migrates token storage to EncryptedSharedPreferences.
- `CacheDatabase` (Room, `cached_responses`) stores serialized API payloads
  (`dashboard_summary_v1`); the Home flow emits cached content first, then refreshes from the
  network and replaces it. Failures surface as `Failure(message)`; the UI then shows the
  cached view with a `CACHED` tag or an honest error/empty state — never fabricated numbers.
- 8–10 s network timeouts; logging interceptor only in debug builds over `http`/`https`.

## Screens: foundation vs. functional

Functional now: app shell, theming, navigation, bottom nav, Home dashboard data binding
(cache + network), all empty/error/loading states.

Foundation (layout locked, behavior Phase 2+): Agent Discovery, Create Agent, Agent Config,
Agent Chat, Teams, Team Workspace, Collaborative Chat/Studio, Workflow Builder/Execution,
Memory, Knowledge Base, Tools, Code Workspace, Tasks, Approvals, Activity, Usage,
Notifications, Profile. Foundation screens carry a yellow `FOUNDATION`-style tag and state
plainly which phase delivers the behavior.

## Responsive behaviour

Layouts use `fillMaxWidth`, weights and `verticalScroll` at 360/390/412 dp width; no fixed
pixel heights on content rows; text wraps; `Scaffold` + `bottomBar` keeps content scrollable
above the nav. Verified by CI build + owner on-device at 360, 390, 412 dp.

## Performance notes for a 3 GB phone

- One Gradle module, no heavy annotation processing except Room KSP.
- No Coil/Glide (no images from network yet); icons are vector drawables.
- Infinite scroll is not used in Phase 1 (lists are static/honest empty states).
- Release R8 is intentionally off until signing exists (owner action).

## Testing

JVM unit tests verify the reference-locked token values (`DesignTokensTest`) and the
bottom-nav contract (`RoutesTest`: order, uniqueness, 22 destinations). Compose UI tests and
screenshot tests are Phase 2 once the toolchain exists locally or on a bigger runner.
