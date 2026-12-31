# Testing Report

## What was actually executed

Execution date: 2026-12-31, commits `51fcd0b` and `d2679a1`.

| Check | Command / run | Result |
|---|---|---|
| Local unit tests | `./gradlew :composeApp:testDebugUnitTest` (Windows, JDK 17, Gradle 8.10.2) | **PASS** — 10/10 tests, 0 failures, 0 errors |
| Local Debug APK | `./gradlew :composeApp:assembleDebug` | **PASS** — `composeApp-debug.apk` built |
| Local Release APK (R8) | `./gradlew :composeApp:assembleRelease` | **PASS** — `composeApp-release-unsigned.apk` (2.6 MB), R8 and lintVital passed |
| Android CI (tests + Debug + Release R8) | GitHub Actions run 52911644359 (push of `51fcd0b`) | **PASS** — all steps green, Debug APK artifact uploaded |
| iOS framework build | GitHub Actions run 52912329463 (`ios-ci.yml`, manual trigger, macos-15) | **PASS** — `linkDebugFrameworkIosSimulatorArm64` green |
| Release rebuild with `allowBackup=false` | `./gradlew :composeApp:assembleRelease` (commit `d2679a1`) | **PASS** — R8 and lintVital passed; merged manifest shows `allowBackup=false` |
| Test-signed release APK | `apksigner sign` with a temporary key (not in repo), then `apksigner verify` | **PASS** — v2/v3 signatures verified; `composeApp-release-test-signed.apk` kept in build output for a phone test |
| Edge Function syntax/type check | `deno check supabase/functions/place-order/index.ts` (Deno 2.9.10, temp download) | **PASS** — exit 0; `idempotency_key` is not sent |
| SQL migrations + RPCs | PostgreSQL 16.4 (portable, temp) with small `auth`/`storage` stubs; 001 then 002 twice, then 001 again | **PASS** — found and fixed a migration bug (see below); re-runs clean |
| DB behavior tests | `verify.sql` on that database | **PASS** — 7/7 (see below) |
| DB concurrency tests | Two parallel `psql` sessions per case on that database (a third session holds the lock to force overlap) | **PASS** — 4/4 (see below) |
| Android CI on latest commit | GitHub Actions run 52915690410 (push of `6ee8ff2`) | **PASS** — all steps green |
| Edge Function deploy/call | manual | **Not run** — no Supabase project for this app, no deploy |
| Device/E2E test | manual | **Not done** — no Android device connected, no iPhone/Xcode run |

The earlier queued Actions runs later started. The queue was slow, not disabled. Two Dependabot PR runs (52862780793, 52864548896) failed before these compile fixes; they must be re-run or rebased after the fix.

DB test found a real migration bug: `products.slug TEXT UNIQUE` creates constraint `products_slug_key`, then the idempotency guard `ALTER TABLE products ADD CONSTRAINT products_slug_key` throws SQLSTATE `42P07` (`duplicate_table`), which `WHEN duplicate_object` does not catch. So `001_initial_schema.sql` failed on a fresh database at that line. Fixed in `001` and `002` by catching `duplicate_object OR duplicate_table` (same for `delivery_areas_branch_name_key`).

DB tests that passed after the fix (plain PostgreSQL 16 with minimal `auth`/`storage` stubs, not a live Supabase instance):
1. `place_order` creates the order, total = 132,000 IQD (2 × 65,000 + 2,000 delivery), stock 8 → 6.
2. Same `request_id` twice returns the same order and does not deduct stock again.
3. Zero-stock variant is rejected with `INSUFFICIENT_STOCK`.
4. Cancelling the order restores stock 6 → 8.
5. `place_order` EXECUTE: `anon` = false, `authenticated` = false, `service_role` = true.
6. `anon` cannot read `orders` (permission denied).
7. `get_order_by_token` returns status for a valid token and `NULL` for an unknown code.

Concurrency tests that passed (real parallel sessions on the same local PostgreSQL 16 database; `anon`/`authenticated` EXECUTE still `false`, `service_role` `true`):
1. Two orders at the same time for a variant with stock 1: one order created, the other rejected with `INSUFFICIENT_STOCK`, final stock 0.
2. Two orders at the same time with the same `request_id`: both return the same `order_id`, one order row, stock 5 → 4 (deducted once).
3. Two cancels at the same time on one order: both updates return `cancelled`, stock 3 → 1 → 3 (restored once).
4. `place_order` EXECUTE: `anon` = false, `authenticated` = false, `service_role` = true.

Two compile errors were found and fixed by the first local build:
- `ShopRepository.kt`: `decodeAs<JsonObject?>()` failed because the type argument must be non-null. Now decodes to `JsonElement` and casts to `JsonObject`.
- `ShopViewModelTest.kt`: called `loadOrders()`, but the method is `loadSavedOrders()`.

Note: Actions emits deprecation warnings for Node.js 20 (`actions/checkout@v4`, `actions/setup-java@v4`, `actions/upload-artifact@v4`, `gradle/actions/setup-gradle@v4`) and for `setup-java@v4`. These do not fail the build today.

## Static inventory of tests (by reading)

`composeApp/src/commonTest/kotlin/iq/jawharatalarab/`

`IqdFormatterTest.kt` — 5 tests
- formats IQD with commas
- normalizes Arabic digits and `+964` / `00964` prefixes
- percent-encodes `#`, spaces and Arabic for the WhatsApp link
- translates statuses and `OUT_OF_STOCK`
- translates server error codes (`INVALID_CUSTOMER_NAME`, `CART_EMPTY`, `BRANCH_NOT_FOUND`, `INVALID_ITEMS`)

`ShopViewModelTest.kt` — 5 tests (fake `ShopDataSource`, `MapSettings`)
- caps cart quantity at variant stock on add and increment
- submits an order (with Arabic-numeral phone) and refreshes status
- resets Turnstile nonce on network failure and keeps the cart
- clears demo cart/orders when the backend mode changes
- increments Turnstile nonce when opening checkout

Total: **10 unit tests**. They compile against `commonTest`; Android runs them on the JVM through `testDebugUnitTest`.

## Gaps

| Area | Status |
|---|---|
| Checkout validation (invalid phone, missing area, short address) | No unit tests |
| Idempotency: same `request_id` twice, also concurrently, returns the same order | Tested on local PostgreSQL (not on live Supabase) |
| `place_order` stock race and double cancel | Tested on local PostgreSQL with parallel sessions |
| `place_order` limits, invalid area | Local test covers zero stock only; limits/invalid area not tested |
| Edge Function validation and error mapping | No tests; `deno check` only |
| Turnstile widget (Android WebView / iOS WKWebView) | No tests; needs instrumentation |
| UI / Compose | No UI tests |
| RLS policies | No tests; verify with README query |

## How to re-run

```
./gradlew :composeApp:testDebugUnitTest            # JVM unit tests (10 tests)
./gradlew :composeApp:assembleDebug                # Debug APK
./gradlew :composeApp:assembleRelease              # R8 release APK
```

All three pass at commit `51fcd0b`.

## Remaining gaps to close

1. No device run yet: Android release APK (`composeApp-release-test-signed.apk`) and iPhone/Xcode run.
2. Edge Function (`place-order`) has no tests and no deploy test.
3. SQL tests ran on plain PostgreSQL with stubs; run the README privilege query on the real Supabase project.
4. Dependabot PRs 3 and 4 were asked to rebase with `@dependabot rebase`; no new run appeared yet (only the old failing runs remain). PRs 1 and 2 are still open.
5. Deprecation warnings for GitHub Actions versions (Node 20, `setup-java@v4`).
