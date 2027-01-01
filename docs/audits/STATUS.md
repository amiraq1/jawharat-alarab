# Audit Status — Jawharat Al-Arab (Hay Al-Wafaa)

Last updated: 2027-01-01

## Branch & Commit Baseline
- `main`: `a16cbc8`
- `fix/ci-turnstile-test-injection` (Draft PR #8): `9138c4b`
- `audit/order-integrity` (Draft PR #9): Stage 1, Stage 2, and Stage 3 complete (do NOT merge or deploy without explicit approval)

## Client Compatibility Matrix (`expected_total_iqd`)

| Client / Version | Sends `expected_total_iqd`? | Compatible with `REQUIRE_EXPECTED_TOTAL=false` (Prod Rollout Step 1–2) | Compatible with `REQUIRE_EXPECTED_TOTAL=true` (Staging / Step 4) |
|---|---|---|---|
| Web (live pre-PR #5/#7) | No | Yes | **No** (`400 EXPECTED_TOTAL_REQUIRED`) |
| Web (PR #9 `audit/order-integrity`) | Yes (`subtotal + fee`) | Yes | Yes |
| Android / iOS (no APK distributed) | N/A | N/A | N/A |
| Android / iOS (PR #9 `audit/order-integrity`) | Yes (`subtotal + fee`) | Yes | Yes |

### Transition & Rollback Plan (Do NOT enable in Production yet)
1. Apply `003_price_guard.sql` + `004_idempotency_payload_guard.sql` and deploy `place-order` with `REQUIRE_EXPECTED_TOTAL=false`.
2. Deploy updated `web/` (PR #9) to Cloudflare Pages and publish Android/iOS builds from PR #9.
3. **Transition window:** 48 hours after Cloudflare Pages deploy, conditioned on Edge Function logs showing 0 requests missing `expected_total_iqd` for 24 consecutive hours.
4. Enable `REQUIRE_EXPECTED_TOTAL=true` (and later apply `005` only after explicit approval).
5. **Rollback:** Set `REQUIRE_EXPECTED_TOTAL=false` in Supabase secrets immediately (no DB migration rollback required).

## Stage 3 — Correctness, UX & Performance

- **Order confirmation contract (`61b023d`):**
  - App (`ShopViewModel.kt`) and Web (`web/index.html`) rotate `pendingRequestId` after a confirmed `PRICE_CHANGED` rejection so the customer's approval starts a fresh attempt, while network timeouts keep `pendingRequestId` intact.
  - PG16 test (`verify_order_integrity.sql` #7) proves retrying an already-committed `request_id` after a price change returns the original order (no duplicate, no `PRICE_CHANGED`).
  - Edge Function `place-order` supports `REQUIRE_EXPECTED_TOTAL=true` (for staging) returning `400 EXPECTED_TOTAL_REQUIRED` when missing/`null`, distinct from `400 INVALID_EXPECTED_TOTAL` (`400`) and `PRICE_CHANGED` (`409`).
- **Variant price display & sorting (`7369c8e`):**
  - Added `ProductPricing.kt` + `ProductPricingTest.kt` (Kotlin) and `getProductDisplayPricing` / `formatProductCardPrice` + `pricing.spec.mjs` (Web).
  - Cards show minimum available variant price (`price_override_iqd ?? base_price_iqd`) with `"ابتداءً من "` when available variants differ; out-of-stock variants never lower the card price; out-of-stock products sort after available ones.
- **UX, RTL & Mocked Performance (`ux_perf.spec.mjs`):**
  - Narrow 320px RTL viewport with `24px` root font-size revealed `#openCartBtn` overflowing off-screen in `<header>`; fixed with `flex-wrap` in `web/index.html`.
  - Verified empty search, offline fail-closed `#outageBanner`, out-of-stock state, and `#checkoutTotal` visibility.
  - **Mocked local benchmark (NOT staging):** `catalogLoadMs=631 ms`, `restRequests=4` (`branches`, `categories`, `products`, `delivery_areas`).

## Verification Separation
- **Passed in CI:** `Web Storefront Playwright CI`, `Supabase SQL & Edge Function CI`, `Android CI`, and `iOS Framework CI` (`linkDebugFrameworkIosSimulatorArm64` compile/link only).
- **Verified on device:** **BLOCKED** (no physical Android/iOS device or live staging endpoint attached in this workspace; all client/web tests use mocked backends).
- **Ready to deploy:** Not yet — awaiting user review of PR #9, production DB state check (`001`/`002`), and explicit deployment approval.
