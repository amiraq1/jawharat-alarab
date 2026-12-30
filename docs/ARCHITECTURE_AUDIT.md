# Architecture Audit

## Repository map (verified)

```
jawharat-alarab/
├── build.gradle.kts, settings.gradle.kts, gradle.properties, gradle/libs.versions.toml
├── gradlew, gradlew.bat, gradle/wrapper/            (added in this pass)
├── local.properties.example
├── .github/workflows/android-ci.yml, ios-ci.yml
├── .github/dependabot.yml                            (added in this pass)
├── composeApp/
│   ├── build.gradle.kts        config injection + AppConfig codegen + Android/iOS targets
│   ├── proguard-rules.pro      R8 keep rules (serialization, Ktor, Supabase, JS bridge)
│   └── src/
│       ├── commonMain/kotlin/iq/jawharatalarab/
│       │   ├── App.kt                  all Compose screens (556 lines)
│       │   ├── core/config/AppConfig   GENERATED at build time (not in git)
│       │   ├── core/format/IqdFormatter.kt
│       │   ├── core/network/SupabaseFactory.kt
│       │   ├── core/platform/          expect/actual: requestId, openExternalUrl, Turnstile
│       │   ├── core/storage/LocalStore.kt
│       │   ├── data/Models.kt          serializable DTOs
│       │   ├── data/ShopRepository.kt  ShopDataSource + Supabase impl + DemoCatalog
│       │   └── ui/ShopViewModel.kt     single StateFlow state holder
│       ├── commonTest/                 10 unit tests
│       ├── androidMain/                MainActivity, WebView Turnstile, AndroidContextHolder
│       └── iosMain/                    MainViewController, WKWebView Turnstile
└── supabase/
    ├── functions/place-order/index.ts  Deno Edge Function
    └── migrations/001_initial_schema.sql, 002_upgrade_hardening.sql
```

Stack (from `gradle/libs.versions.toml`): Kotlin 2.1.0, Compose Multiplatform 1.7.3, AGP 8.7.3, Ktor 3.0.3, supabase-kt 3.0.3, Coil 3.0.4, multiplatform-settings 1.3.0. minSdk 24, targetSdk 35, JVM 17.

## Data flow

```
App (Compose) -> ShopViewModel (StateFlow<ShopUiState>) -> ShopDataSource
                                                   ├── ShopRepository -> Supabase (PostgREST, Functions)
                                                   └── DemoCatalog (when SUPABASE_URL is not https)
LocalStore (Settings) <- cart / favourites / saved orders
place-order Edge Function -> Turnstile siteverify -> RPC place_order -> Telegram alert
```

## Strengths

- Clear dependency direction: UI -> ViewModel -> data interface -> Supabase or demo data.
- `ShopDataSource` and `LocalStore` are injectable; tests use fakes and `MapSettings`.
- Security logic lives on the server (RLS + RPC privileges); the client holds only the anon key by design.
- `AppConfig` is generated from environment/local properties; no secrets in git.
- Idempotency: one `request_id` per cart state; retrying a timed-out submit returns the same order.

## Findings

| ID | Severity | Finding | Recommendation |
|---|---|---|---|
| A1 | Minor | `App.kt` holds six screens and shared UI in one file | Split into one file per screen when the next feature arrives; not urgent |
| A2 | Minor | ViewModel is created with `remember` and no Android lifecycle awareness; rotation recreates it and reloads data | Use a lifecycle ViewModel in `androidMain` later; cart/orders survive via LocalStore |
| A3 | Info | `DemoCatalog` is used by the demo runtime and by tests | Acceptable; keep demo data in sync with SQL seed |
| A4 | Info | No navigation library; screen choice is a `when` over state | Fine for 6 screens; add navigation when deep links are needed |
| A5 | Minor | `refreshSavedOrders` refreshes orders sequentially | Run in parallel when a user has many orders |
| A6 | Info | No in-app admin UI; staff use Supabase dashboard, protected by RLS | Fits the current business model; see roadmap P3 |

## Verification

- Code reading of every file in the repository (about 3,400 lines at import).
- No dead code, no TODO/FIXME markers, no duplicated business rules found.
- No architecture refactor was done: nothing justified a rewrite.
