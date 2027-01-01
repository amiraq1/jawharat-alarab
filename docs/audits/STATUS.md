# Audit Status — Jawharat Al-Arab (Hay Al-Wafaa)

Last updated: 2027-01-01

## Branch & Commit Baseline
- `main`: `a16cbc8`
- `fix/ci-turnstile-test-injection` (Draft PR #8): `9138c4b`
- `audit/order-integrity` (Draft PR #9): Stage 1 complete; Stage 2 security fixes applied (awaiting approval for web `Origin` `expected_total_iqd` enforcement and Stage 3 go-ahead)

## Stage 2 — Security & Privacy Findings

| Area | Severity | Status | Summary & Fix |
|---|---|---|---|
| Web settings panel (`#configModal` / `ja_web_config`) | P1 | Fixed (`300783d`) | Removed `#configModal`, `#openConfigBtn`, `#footerConfigBtn` from `web/index.html`; ignored & removed any saved `ja_web_config` in `localStorage`. Verified by Playwright Test 3. |
| CI secrets on PRs & unit tests | P1 | Fixed (`e2b7507`) | Unit tests and `pull_request` builds in `android-ci.yml` and `ios-ci.yml` now use dummy config (`https://example.invalid`). Real secrets are passed only on `android-ci.yml` `push` to `main` or `workflow_dispatch`. Added `permissions: contents: read` to all workflows. |
| RLS, grants, `SECURITY DEFINER`, `search_path` | P0 | Verified (`e2b7507`) | Added `supabase/tests/verify_security_rls.sql` (PG16): verified all `SECURITY DEFINER` functions pin `search_path=public`, `anon` has no `SELECT` on `orders`/`order_items`/`staff_profiles`, `anon`/`authenticated` cannot execute `place_order`/`claim_order_notification`, `get_order_by_token` returns no PII, and non-staff `authenticated` sees 0 rows. |
| `x-forwarded-for` spoofing & input limits | P2 | Fixed | Updated `extractClientIp` in `place-order/index.ts` to prefer `cf-connecting-ip`, `x-real-ip`, or rightmost `x-forwarded-for` entry; added 32 KB body cap (`413`) and string length limits (`customer_name <= 100`, `address_note <= 300`). Residual note: in-memory `ipHits` is per-isolate (Cloudflare WAF + Turnstile provide durable edge protection). |
| Secrets in APK / Web / Logs | P0 | Verified | Zero `service_role`, `TURNSTILE_SECRET_KEY`, or `TELEGRAM_BOT_TOKEN` references in `composeApp/` or `web/`. `AndroidManifest.xml` sets `android:allowBackup="false"`. |
| Turnstile fail-closed & retry flow | P1 | Verified | `verifyCaptcha` fails closed (`503` if secret/hostname missing, `403` if token missing/hostname mismatch). App & Web reset single-use Turnstile tokens on retry. |
| PII in client storage | P2 | Backlog / Note | `web/index.html` stores no PII in `localStorage`. Android `LocalStore.kt` stores `SavedOrderRef.notificationText` (contains name/phone/address for WhatsApp handoff) in `SharedPreferences` (`allowBackup="false"`). |

## Proposal (Awaiting Approval): Require `expected_total_iqd` for Web `Origin`
- In `supabase/functions/place-order/index.ts`: when `req.headers.get("origin")` matches `ALLOWED_ORIGIN` (the web storefront, which will deploy with `expected_total_iqd`), reject missing `expected_total_iqd` with `400 EXPECTED_TOTAL_REQUIRED` — while keeping it optional for requests without the web `Origin` until old web caches expire, or until `005` makes it mandatory globally.

## Stage 3 Backlog
- **Variant price display and sorting bug:** Product cards in `App.kt` and `web/index.html` display and sort by `base_price_iqd` instead of the selected/minimum variant `price_override_iqd`.

## Test Evidence (Stage 2)
- `.\gradlew.bat :composeApp:testDebugUnitTest :composeApp:assembleDebug :composeApp:assembleRelease --no-daemon` (with dummy `https://example.invalid`): **PASS** (20/20 unit tests + Debug & Release R8).
- `psql ... -f supabase/tests/verify_security_rls.sql`: **PASS** (`ALL_SECURITY_RLS_TESTS_PASSED`).
- `psql ... -f supabase/tests/verify_price_guard.sql` & `verify_order_integrity.sql`: **PASS**.
- `deno check supabase/functions/place-order/index.ts` & `deno test --allow-env supabase/functions/place-order/index_test.ts`: **PASS** (4/4 passed).
- `npm test` in `tests/web/` (Playwright): **PASS** (3/3 passed).
