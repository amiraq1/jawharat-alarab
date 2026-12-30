# Testing Report

## What was actually executed

| Check | Command / run | Result |
|---|---|---|
| Android CI (tests + Debug + Release R8) | GitHub Actions run 52819574195 (push of `93dff4e`) | **Not executed** — stayed `queued` for more than 30 minutes; likely an Actions runner/minutes issue on the account |
| iOS framework build | `ios-ci.yml` (manual trigger) | **Not executed** |
| Local Gradle build | `./gradlew :composeApp:testDebugUnitTest` | **Not run** — no local Gradle before this pass; wrapper added but no build was executed here |
| Edge Function | `deno check` / deploy test | **Not run** — no Deno/CLI in this environment |
| SQL migrations | applied to a database | **Not run** — no database access used (by policy) |
| Device/E2E test | manual | **Not done** |

No test result is reported as passing. The table above is the full evidence.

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
| Idempotency: same `request_id` twice returns the same order | No SQL test |
| `place_order` stock race, limits, invalid area | No SQL test |
| Edge Function validation and error mapping | No tests |
| Turnstile widget (Android WebView / iOS WKWebView) | No tests; needs instrumentation |
| UI / Compose | No UI tests |
| RLS policies | No tests; verify with README query |

## How to run once a runner is available

```
./gradlew :composeApp:testDebugUnitTest            # JVM unit tests
./gradlew :composeApp:assembleDebug                # Debug APK
./gradlew :composeApp:assembleRelease              # R8 release APK
```

Expected: 10 tests, all passing on the code as reviewed. This expectation is **unverified**.

## Blockers to a trustworthy test gate

1. GitHub Actions must actually start for this repository. The Account Actions quota/billing page is the likely cause; `actions/billing` API returned 404 for the token.
2. iOS needs a macOS runner and a manual workflow run.
3. A real device run is required for Turnstile and checkout.
