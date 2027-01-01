# Release Decision — Jawharat Al-Arab (Hay Al-Wafaa)

- **Pull Request:** [PR #9](https://github.com/amiraq1/jawharat-alarab/pull/9) (`audit/order-integrity` -> `main`)
- **Release Candidate Commit (Tested Code):** `ef47094`
- **Overall Verdict:** **NO-GO / INCOMPLETE** (Required isolated staging and physical device verification are `BLOCKED`; no merge, deploy, or production migration authorized)

---

## 1. Independent Platform Decisions

- **Web (`web/`):** **NO-GO (temporary)** — All mocked Playwright, SQL, and Deno tests pass in CI, and the shared server changes (`003`, `004`, `place-order` with `REQUIRE_EXPECTED_TOTAL=false`) are backward-compatible with the live pre-PR #5/#7 web storefront. However, Web release is blocked until the end-to-end checkout acceptance suite passes on an isolated staging environment. Web release is evaluated independently and is **not** blocked by iOS.
- **Android (`composeApp/`):** **NO-GO** — Android CI (`testDebugUnitTest`, `assembleDebug`, `assembleRelease` with R8) passed on `ef47094`, but CI uses mocked/dummy configuration (`https://example.invalid`). Release requires testing the candidate Release APK on a physical Android device against staging (Turnstile WebView + Supabase).
- **iOS (`composeApp/`):** **OUT OF SCOPE (for initial release)** — Unless explicitly approved for launch. `ios-ci.yml` (`linkDebugFrameworkIosSimulatorArm64`) proves only that the shared KMP framework compiles and links; it does **not** verify a signed, distributable iOS app or runtime checkout flow.

---

## 2. Staging Blocker & Actionable Acceptance Checklist

> Production must **never** be used as a staging substitute. Until the items below are provisioned, staging verification is **BLOCKED**.

### Staging Provisioning Checklist

| Requirement | Status | Owner |
|---|---|---|
| Isolated Supabase staging project (`001` -> `002` -> `003` -> `004` applied; `place-order` deployed with `REQUIRE_EXPECTED_TOTAL=false` initially) | **BLOCKED** (not provisioned in workspace) | Backend / Repo Maintainer |
| Cloudflare Pages preview deployment of `web/` from `PR #9` | **BLOCKED** | Web / Repo Maintainer |
| Cloudflare Turnstile staging sitekey & secret with `TURNSTILE_ALLOWED_HOSTNAME` matching preview domain | **BLOCKED** | Infra / Cloudflare Admin |
| Non-PII seed inventory data (including variant `price_override_iqd` and `stock_qty = 1` race item) | **BLOCKED** | QA / Branch Ops |

### Staging Acceptance Test Matrix (To Execute Once Provisioned)

| # | Test Scenario | Expected Result | Actual Result | Redacted Evidence Link |
|---|---|---|---|---|
| S1 | Delivery checkout on Web & Android RC (`expected_total_iqd = subtotal + fee`) | `200 OK`, order created, stock decremented once, 1 Telegram alert | **BLOCKED** | Pending staging run |
| S2 | Pickup checkout on Web & Android RC (`expected_total_iqd = subtotal`, `fee = 0`) | `200 OK`, order created with `delivery_fee_iqd = 0` | **BLOCKED** | Pending staging run |
| S3 | Price/fee mismatch (`PRICE_CHANGED`) | `409 PRICE_CHANGED`, 0 orders written, 0 stock reserved, cart preserved, new `request_id` succeeds on re-confirm | **BLOCKED** | Pending staging run |
| S4 | Timeout / lost response retry (same `request_id` + payload) | Original order returned, 0 duplicate orders, 0 duplicate Telegram alerts | **BLOCKED** | Pending staging run |
| S5 | Backward compatibility: live pre-PR #5/#7 web client (no `expected_total_iqd`) against new server (`REQUIRE_EXPECTED_TOTAL=false`) | `200 OK` | **BLOCKED** | Pending staging run |
| S6 | Strict staging mode (`REQUIRE_EXPECTED_TOTAL=true`) | Missing/`null` -> `400 EXPECTED_TOTAL_REQUIRED`; invalid -> `400 INVALID_EXPECTED_TOTAL`; mismatch -> `409 PRICE_CHANGED` | **BLOCKED** | Pending staging run |

---

## 3. Criteria for Enabling `REQUIRE_EXPECTED_TOTAL=true`

- **Keep `REQUIRE_EXPECTED_TOTAL=false` in production** at initial launch.
- Time alone (e.g., 48 hours) is **not** sufficient ("0 out of 0 orders is not compatibility evidence").
- Enable `REQUIRE_EXPECTED_TOTAL=true` only when **all** of the following are met using **aggregate counters only** (no order payloads or PII logged):
  1. At least **48 hours** have elapsed since Cloudflare Pages deployment of `PR #9`.
  2. Minimum sample size reached: `eligible_create_order_attempts_total >= 50` in the measurement window.
  3. `missing_expected_total_count == 0` over **24 consecutive hours** within that window.
  4. A **stale open browser tab** test (page opened before deploy, kept open across deploy, then submitted) has been verified in staging for both `REQUIRE_EXPECTED_TOTAL=false` and `REQUIRE_EXPECTED_TOTAL=true`.

---

## 4. Separated Rollback Plans

- **Web (`web/` on Cloudflare Pages):** Roll back to the previous Cloudflare Pages deployment via Cloudflare dashboard/CLI. Independent of DB migrations `003`/`004`.
- **Edge Function (`place-order`):**
  - **Config toggle:** Set `REQUIRE_EXPECTED_TOTAL=false` via `supabase secrets set REQUIRE_EXPECTED_TOTAL=false`. (`index.ts` reads `Deno.env.get("REQUIRE_EXPECTED_TOTAL")` per request; verify in staging whether secret updates take effect immediately or require `supabase functions deploy` / isolate recycle.)
  - **Code rollback:** Redeploy the prior `place-order` revision if needed.
- **Migration `003_price_guard.sql`:** Backward-compatible (`p_expected_total_iqd INTEGER DEFAULT NULL`). Rollback if ever required: `CREATE OR REPLACE FUNCTION place_order` restoring the 8-arg signature.
- **Migration `004_idempotency_payload_guard.sql`:** Backward-compatible (`request_hash` and `notification_claimed_at` are nullable). Rollback if ever required: restore `003`'s `place_order` and `001`'s `build_order_response`.
- **Migration `005` (Future DB-level NOT NULL enforcement — NOT approved, NOT applied):**
  - Setting `REQUIRE_EXPECTED_TOTAL=false` in the Edge Function is **not** a rollback for `005` if `005` enforces `expected_total_iqd` inside PostgreSQL. `005` requires a separate approval and its own SQL rollback.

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
| **Web (`web/`)** | **NO-GO (temporary)** | CI Playwright + SQL + Deno green on `ef47094` ([PR #9](https://github.com/amiraq1/jawharat-alarab/pull/9)) | Isolated staging E2E checkout tests (S1–S6) + stale-tab test | Web & Backend Maintainers |
| **Android (`composeApp/`)** | **NO-GO** | Android CI unit tests + Debug & Release R8 green on `ef47094` ([Run #53142890993](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142890993)) | Candidate Release APK tested on physical Android device against staging | Android Maintainer / QA |
| **iOS (`composeApp/`)** | **OUT OF SCOPE** | `ios-ci.yml` framework link green on `ef47094` ([Run #53142886513](https://github.com/amiraq1/jawharat-alarab/actions/runs/53142886513)) | Explicit iOS launch approval, Xcode app wrapper, physical device test | Product Owner / iOS Maintainer |
