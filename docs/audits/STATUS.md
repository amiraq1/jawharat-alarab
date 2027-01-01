# Audit Status — Jawharat Al-Arab (Hay Al-Wafaa)

Last updated: 2027-01-01

## Branch & Commit Baseline
- `main`: `a16cbc8`
- `fix/ci-turnstile-test-injection` (Draft PR #8): `9138c4b` — Android CI green ([Run #53117361243](https://github.com/amiraq1/jawharat-alarab/actions/runs/53117361243))
- `ios-ci.yml` on `main`: green ([Run #53116772344](https://github.com/amiraq1/jawharat-alarab/actions/runs/53116772344))
- `audit/order-integrity`: `c5e942a` (plus this `STATUS.md` commit)
- Open upstream PRs (untouched): PR #5 (`web-v2.2`, `2533469`), PR #6 (`fix/checkout-price-recheck`, `a801edb`), PR #7 (`feat/server-price-guard`, `788cd50`)

## Stage 1 — Order Integrity Findings & Fixes

| # | Severity | Status | Summary | Fix Commit / File |
|---|---|---|---|---|
| 1 | P0 | Fixed | App did not send `expected_total_iqd` | `027f913` (`Models.kt`, `ShopViewModel.kt`) |
| 2 + 5 | P0 | Fixed | App did not persist `pendingRequestId` / `hasAttemptedSubmit`; server ignored payload changes on `request_id` replay | `39877f0` (`004_idempotency_payload_guard.sql`, `place-order/index.ts`), `027f913` (`LocalStore.kt`, `ShopViewModel.kt`, `ShopRepository.kt`) |
| 3 | P1 | Fixed | Idempotent replay re-sent Telegram alert even after `notified_at` was set | `39877f0` (`004_idempotency_payload_guard.sql`, `place-order/index.ts`) |
| 4 | P0 | Fixed | `ShopRepository.placeOrder` returned fake demo order when `client == null` in Release | `c5e942a` (`PlatformActions*.kt`, `ShopRepository.kt`) |
| 6 | P2 | Open (Stage 2) | In-memory rate limiting keyed on first `x-forwarded-for` value | `supabase/functions/place-order/index.ts` |
| 7 | P2 | Open (Stage 2) | Turnstile runs before idempotency lookup; verify retry flow | `supabase/functions/place-order/index.ts` |

## Test Evidence (Stage 1)
- `.\gradlew.bat :composeApp:testDebugUnitTest :composeApp:assembleDebug :composeApp:assembleRelease --no-daemon`: **PASS** (exit code 0; 20/20 unit tests: `IqdFormatterTest` 5, `ShopRepositoryTest` 2, `ShopViewModelTest` 13; Debug & Release R8 APKs built).
- `psql -h localhost -p 5433 -U postgres -d jawharat_test -v ON_ERROR_STOP=1 -f supabase/tests/verify_price_guard.sql`: **PASS** (`ALL_PRICE_GUARD_SQL_TESTS_PASSED`).
- `psql -h localhost -p 5433 -U postgres -d jawharat_test -v ON_ERROR_STOP=1 -f supabase/tests/verify_order_integrity.sql`: **PASS** (`ALL_ORDER_INTEGRITY_SQL_TESTS_PASSED`).
- Concurrent 2-session last-item race test (`stock_qty = 1`): **PASS** (1 order created, 1 `INSUFFICIENT_STOCK`, `stock_qty = 0`).
- `deno check supabase/functions/place-order/index.ts`: **PASS** (exit code 0).

## Next Step
- Await user go-ahead for **Stage 2 — Security and privacy**.
