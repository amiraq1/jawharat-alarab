# Release Decision — Jawharat Al-Arab (Hay Al-Wafaa)

- **Pull Request:** [PR #9](https://github.com/amiraq1/jawharat-alarab/pull/9) (`audit/order-integrity` -> `main`)
- **Release Candidate Commit (Tested Code):** `ef47094`
- **Overall Verdict:** **GO FOR WEB (Direct-to-Production — Staging Waived by Owner)**; **NO-GO for Android**; **OUT OF SCOPE for iOS**.

---

## 1. Independent Platform Decisions

- **Web (`web/`): GO (Direct-to-Production — Staging Waived)** — Mocked Playwright, SQL, and Deno CI checks all passed on `ef47094`. By explicit owner decision, the isolated staging requirement is waived in favor of direct-to-production rollout with `REQUIRE_EXPECTED_TOTAL=false`, followed immediately by a mandatory **Post-Deploy Production Smoke Test**. Web release is evaluated independently of Android and iOS.
- **Android (`composeApp/`): NO-GO** — Android CI (`testDebugUnitTest`, `assembleDebug`, `assembleRelease` with R8) passed on `ef47094` using dummy config (`https://example.invalid`). Remains `NO-GO` until the candidate Release APK is tested on a physical Android device against a live/configured backend.
- **iOS (`composeApp/`): OUT OF SCOPE (for initial release)** — Unless explicitly approved for launch. `ios-ci.yml` (`linkDebugFrameworkIosSimulatorArm64`) proves only that the shared KMP framework compiles and links; it does not verify a signed, distributable iOS app or runtime checkout flow.

---

## 2. Known Production Baseline & Post-Deploy Smoke Test Gate

The following production baseline facts were confirmed in prior inspection:

- Migration `003_price_guard` is applied.
- `place-order` Edge Function version **8** is active, version **v2.3**, with `verify_jwt=false`.
- The database `place_order` function has a **9-argument signature**, uses `FOR SHARE` locks, and has a `PRICE_CHANGED` guard.

### Staging Status
- **Staging Waived by Owner:** Pre-deploy isolated staging (`S1–S6`) is waived by the project owner.

### Mandatory Post-Deploy Production Smoke Test
Execute immediately after deploying `004_idempotency_payload_guard.sql`, `place-order` (`REQUIRE_EXPECTED_TOTAL=false`), and `web/` to `https://jawharat-alarab.amnabd.com/`:

| # | Post-Deploy Check | Expected Result |
|---|---|---|
| P1 | Submit one real delivery test order from `https://jawharat-alarab.amnabd.com/` | `200 OK`; `expected_total_iqd` sent and accepted; order created in `orders`; stock decremented once in `product_variants`; exactly one Telegram alert delivered |
| P2 | Cancel the smoke-test order via staff/admin SQL (`UPDATE orders SET status = 'cancelled' ...`) | Order status transitions to `cancelled`; stock is restored to its pre-smoke-test quantity |

---

## 3. Criteria for Enabling `REQUIRE_EXPECTED_TOTAL=true`

**Initial-release policy:** deploy with `REQUIRE_EXPECTED_TOTAL=false`.

Enabling strict mode in production is a separate later decision. Time alone (e.g., 48 hours) is not sufficient (“0 out of 0 orders is not compatibility evidence”). Enable `REQUIRE_EXPECTED_TOTAL=true` only when all of the following are met using aggregate counters only (no order payloads or PII logged):

1. At least **48 hours** have elapsed since Cloudflare Pages deployment of `PR #9`.
2. Minimum sample size reached: `eligible_create_order_attempts_total >= 50` in the measurement window.
3. `missing_expected_total_count == 0` over **24 consecutive hours** within that window.
4. A stale open browser tab behavior check has been accounted for (or verified).

---

## 4. Separated Rollback Plans

- **Web (`web/` on Cloudflare Pages):** Roll back to the previous Cloudflare Pages deployment via Cloudflare dashboard/CLI. Independent of DB migrations `003`/`004`.
- **Edge Function (`place-order`):**
  - **Config toggle:** Set `REQUIRE_EXPECTED_TOTAL=false` via `supabase secrets set REQUIRE_EXPECTED_TOTAL=false` (and redeploy if needed).
  - **Code rollback:** Redeploy the prior `place-order` revision if needed.
- **Migration `003_price_guard.sql`:** Part of the production baseline. Rollback if ever required: restore the 8-argument `place_order` signature.
- **Migration `004_idempotency_payload_guard.sql`:** Backward-compatible (`request_hash` and `notification_claimed_at` are nullable). Rollback if ever required: restore `003`'s `place_order` and `001`'s `build_order_response`.
- **Migration `005` (Future DB-level NOT NULL enforcement — NOT approved, NOT applied):**
  - Setting `REQUIRE_EXPECTED_TOTAL=false` in the Edge Function is not a rollback for `005` if `005` enforces `expected_total_iqd` inside PostgreSQL. `005` requires separate approval and its own SQL rollback.

---

## 5. Evidence Summary (Commit `ef47094`)

- **Passed in CI (Mocked / Local Services Only):**
  - `Supabase SQL & Edge Function CI`: [Run #53142891043](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142891043) — **success**
  - `Web Storefront Playwright CI`: [Run #53142890966](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142890966) — **success**
  - `Android CI (Tests + Debug & Release R8 APK)`: [Run #53142890993](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142890993) — **success**
  - `iOS Framework CI (Future Expansion)`: [Run #53142886513](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142886513) — **success** (compile/link only)
- **Local Mocked Baseline (NOT production, NOT a performance improvement claim):** `catalogLoadMs = 631 ms`, `restRequests = 4` (`tests/web/ux_perf.spec.mjs`).

---

## 6. Final Release Decision Table

| Platform | GO / NO-GO | Evidence | Missing Condition | Owner |
|---|---|---|---|---|
| **Web (`web/`)** | **GO (Direct-to-Production — Staging Waived)** | CI Playwright + SQL + Deno green on `ef47094`; staging waived by owner | Post-Deploy Production Smoke Test (P1–P2) immediately after deploy | Web & Backend Maintainers |
| **Android (`composeApp/`)** | **NO-GO** | Android CI unit tests + Debug & Release R8 green on `ef47094` | Candidate Release APK tested on physical device against live/configured backend | Android Maintainer / QA |
| **iOS (`composeApp/`)** | **OUT OF SCOPE** | `ios-ci.yml` framework link green on `ef47094` ([Run #53142886513](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142886513)) | Explicit iOS launch approval, Xcode app wrapper, physical device test | Product Owner / iOS Maintainer |
