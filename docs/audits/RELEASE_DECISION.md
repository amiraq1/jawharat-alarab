# Release Decision — Jawharat Al-Arab (Hay Al-Wafaa)

- **Pull Request:** [PR #9](https://github.com/amiraq1/jawharat-alarab/pull/9) (`audit/order-integrity` -> `main`)
- **Release Candidate Commit (Tested Code):** `ef47094`
- **Overall Verdict:** **NO-GO / INCOMPLETE** — Staging evidence for S1–S6 is `BLOCKED`. This decision does not authorize a merge, release, further production deployment, or further production migration.

---

## 1. Independent Platform Decisions

- **Web (`web/`): NO-GO** — Mocked Playwright, SQL, and Deno CI checks passed for `ef47094`; they do not replace isolated staging evidence. Keep Web at NO-GO until the S1–S6 staging rows below are completed with passing results and redacted evidence. The known production baseline is recorded in Section 2 and is not staging evidence. Web release is evaluated independently of iOS.
- **Android (`composeApp/`): NO-GO** — Android CI (`testDebugUnitTest`, `assembleDebug`, `assembleRelease` with R8) passed on `ef47094`, using mocked/dummy configuration (`https://example.invalid`). Keep Android at NO-GO until the S1–S6 staging rows are completed; S1 and S2 must include the candidate Release APK on a physical Android device against staging.
- **iOS (`composeApp/`): OUT OF SCOPE (for initial release)** — Unless explicitly approved for launch. `ios-ci.yml` (`linkDebugFrameworkIosSimulatorArm64`) proves only that the shared KMP framework compiles and links; it does not verify a signed, distributable iOS app or runtime checkout flow.

---

## 2. Known Production Baseline and Staging Blocker

The following production facts were confirmed in the prior inspection and are carried forward here without querying or changing production for this update:

- Migration `003_price_guard` is applied.
- `place-order` Edge Function version **8** is active, version **v2.3**, with `verify_jwt=false`.
- The database `place_order` function has a **9-argument signature**, uses `FOR SHARE` locks, and has a `PRICE_CHANGED` guard.

These facts describe the production baseline only. They do not establish that S1–S6 passed, authorize a production change, or establish the current production value of `REQUIRE_EXPECTED_TOTAL`. That value is not asserted here. Production must never be used as a staging substitute.

### Staging Provisioning Checklist

| Requirement | Status | Owner |
|---|---|---|
| Isolated Supabase staging project (`001` -> `002` -> `003` -> `004` applied; `place-order` deployed with `REQUIRE_EXPECTED_TOTAL=false` initially) | **BLOCKED** (not provisioned in workspace) | Backend / Repo Maintainer |
| Cloudflare Pages preview deployment of `web/` from `PR #9` | **BLOCKED** | Web / Repo Maintainer |
| Cloudflare Turnstile staging sitekey and secret with `TURNSTILE_ALLOWED_HOSTNAME` matching preview domain | **BLOCKED** | Infra / Cloudflare Admin |
| Non-PII seed inventory data (including variant `price_override_iqd` and `stock_qty = 1` race item) | **BLOCKED** | QA / Branch Ops |

### Staging Acceptance Test Matrix (Run Once Staging Is Provisioned)

| # | Test Scenario | Expected Result | Actual Result | Redacted Evidence Link |
|---|---|---|---|---|
| S1-Web | Delivery checkout on Web preview (`expected_total_iqd = subtotal + fee`) | `200 OK`; order created; stock decremented once; one Telegram alert | **BLOCKED** | Pending staging run |
| S1-Android | Delivery checkout on candidate Android Release APK on a physical device (`TURNSTILE_BASE_URL` set to staging domain) | `200 OK`; order created; stock decremented once; one Telegram alert | **BLOCKED** | Pending staging run |
| S2-Web | Pickup checkout on Web preview (`expected_total_iqd = subtotal`, `fee = 0`) | `200 OK`; order created with `delivery_fee_iqd = 0` | **BLOCKED** | Pending staging run |
| S2-Android | Pickup checkout on candidate Android Release APK on a physical device (`expected_total_iqd = subtotal`, `fee = 0`) | `200 OK`; order created with `delivery_fee_iqd = 0` | **BLOCKED** | Pending staging run |
| S3 | Price/fee mismatch (`PRICE_CHANGED`) | `409 PRICE_CHANGED`; 0 orders written; 0 stock reserved; cart preserved; new `request_id` succeeds on re-confirm | **BLOCKED** | Pending staging run |
| S4 | Timeout / lost-response retry (committed first attempt; retry with same `request_id` + payload and a **fresh Turnstile token**) | Original order returned; 0 duplicate orders; 0 duplicate Telegram alerts | **BLOCKED** | Pending staging run |
| S5 | Backward compatibility: legacy pre-PR #5/#7 Web client (no `expected_total_iqd`) kept open across preview deploy on staging (`REQUIRE_EXPECTED_TOTAL=false`) | `200 OK` | **BLOCKED** | Pending staging run |
| S6 | Strict staging mode (`REQUIRE_EXPECTED_TOTAL=true`), then revert to `false` and re-test missing field | Missing/`null` -> `400 EXPECTED_TOTAL_REQUIRED`; invalid -> `400 INVALID_EXPECTED_TOTAL`; mismatch -> `409 PRICE_CHANGED`; after revert to `false`, missing field -> `200 OK` | **BLOCKED** | Pending staging run |

For each row, enter the observed staging result and a redacted evidence link. Do not mark a row passed based on CI mocks or production behavior. If all six rows pass, the release-decision update is to enter those results/evidence and update the platform verdicts; no production query or mutation is part of that update.

---

## 3. Criteria for Enabling `REQUIRE_EXPECTED_TOTAL=true`

**Initial-release policy:** keep `REQUIRE_EXPECTED_TOTAL=false`. This is a policy for the initial release, not a statement about the currently configured production value.

Enabling strict mode in production is a separate later decision. Time alone (e.g., 48 hours) is not sufficient (“0 out of 0 orders is not compatibility evidence”). Enable `REQUIRE_EXPECTED_TOTAL=true` only when all of the following are met using aggregate counters only (no order payloads or PII logged):

1. At least **48 hours** have elapsed since Cloudflare Pages deployment of `PR #9`.
2. Minimum sample size reached: `eligible_create_order_attempts_total >= 50` in the measurement window.
3. `missing_expected_total_count == 0` over **24 consecutive hours** within that window.
4. A stale open browser tab (page opened before deploy, kept open across deploy, then submitted) has been verified in staging for both `REQUIRE_EXPECTED_TOTAL=false` and `REQUIRE_EXPECTED_TOTAL=true`.

This later strict-mode gate is separate from the current NO-GO staging decision. Passing S1–S6 does not by itself authorize a production toggle or other production change.

---

## 4. Separated Rollback Plans

- **Web (`web/` on Cloudflare Pages):** Roll back to the previous Cloudflare Pages deployment via Cloudflare dashboard/CLI. Independent of DB migrations `003`/`004`.
- **Edge Function (`place-order`):**
  - **Config toggle:** Set `REQUIRE_EXPECTED_TOTAL=false` via `supabase secrets set REQUIRE_EXPECTED_TOTAL=false`. (`index.ts` reads `Deno.env.get("REQUIRE_EXPECTED_TOTAL")` per request; verify in staging whether secret updates take effect immediately or require `supabase functions deploy` / isolate recycle.)
  - **Code rollback:** Redeploy the prior `place-order` revision if needed.
- **Migration `003_price_guard.sql`:** `003` is part of the known production baseline. Any rollback would be a separately approved production operation; if ever required, restore the 8-argument `place_order` signature.
- **Migration `004_idempotency_payload_guard.sql`:** Backward-compatible (`request_hash` and `notification_claimed_at` are nullable). In an environment where `004` is applied, rollback if ever required by restoring `003`'s `place_order` and `001`'s `build_order_response`.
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
| **Web (`web/`)** | **NO-GO** | CI Playwright + SQL + Deno green on `ef47094`; known production baseline in Section 2 | Passing S1–S6 staging results with each result/evidence row populated | Web & Backend Maintainers |
| **Android (`composeApp/`)** | **NO-GO** | Android CI unit tests + Debug & Release R8 green on `ef47094`; known production baseline in Section 2 | Passing S1–S6 staging results with each result/evidence row populated; S1 and S2 on a physical device using the candidate Release APK | Android Maintainer / QA |
| **iOS (`composeApp/`)** | **OUT OF SCOPE** | `ios-ci.yml` framework link green on `ef47094` ([Run #53142886513](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142886513)) | Explicit iOS launch approval, Xcode app wrapper, physical device test | Product Owner / iOS Maintainer |
