# Executive Summary — Jawharat Al Arab

Date: 2026-12-30
Version audited: v1.6 (commit `93dff4e`), plus the v1.6.1 hardening changes in this branch.

## What the product is

Jawharat Al Arab (جوهرة العرب) is a **guest checkout storefront app** for the Hay Al-Wafaa branch in Najaf, Iraq.
It is a **Kotlin / Compose Multiplatform** mobile app (Android first, iOS targets ready) backed by **Supabase**:

- Catalog: branches, categories, products, variants (colour + size + branch stock), delivery areas.
- Cart and favourites: local only (multiplatform-settings).
- Ordering: cash on delivery or branch pickup. One Edge Function (`place-order`) verifies Cloudflare Turnstile, calls the atomic `place_order` SQL RPC, and sends a Telegram alert to staff.
- Order tracking: guest token lookup (`get_order_by_token`), no customer accounts.
- Staff operations: Supabase dashboard + row-level security (no in-app admin screen).

This matches a single-branch retail shop with COD. No payment gateway, no web frontend, no customer login exist, and none were invented during this audit.

## Overall assessment

| Area | Rating | Notes |
|---|---|---|
| Architecture | Good | Small, clear layers; one 556-line UI file is the main debt |
| Security | Good | Fail-closed Turnstile, service-role-only RPC, tight RLS, no secrets in repo |
| Data integrity | Strong | Atomic idempotent order RPC, stock locking, strict status machine, restock on cancel |
| Performance | Adequate | R8 enabled, stable list keys; 3 startup calls now run in parallel |
| UI/UX | Adequate | Clean RTL Material 3 Arabic UI; gaps: app icon, qty picker, inline validation, contrast |
| Testing | Weak evidence | 10 unit tests exist; **CI run stayed queued and never executed** |
| DevOps | Fair | Workflows exist; Gradle wrapper added; no release signing/upload |

## Changes made in this pass (all small and reversible)

1. Added Gradle Wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`, Gradle 8.10.2). Workflows now call `./gradlew`.
2. `ShopViewModel`: the three catalog loads after the branch load now run in parallel (`async`/`await`) instead of sequentially.
3. Product detail screen scrolls on small screens; the CTA button stays pinned.
4. Checkout name/phone fields are single-line; phone field opens the phone keyboard.
5. Home shows "لا توجد نتائج مطابقة للبحث" when a search/filter matches nothing.
6. Edge `place-order`:
   - fails closed when `TURNSTILE_ALLOWED_HOSTNAME` is missing;
   - Telegram alert has a 5 s timeout so it cannot delay the order response;
   - unknown SQL errors now return HTTP 500 instead of 400.
7. Version aligned: `versionCode 6`, `versionName 1.6.0`; README updated to v1.6 and documents the wrapper and `docs/`.
8. Added `.github/dependabot.yml` (monthly Gradle + Actions updates).
9. Added the eight audit documents in `docs/`.

## What was NOT verified (important)

- **No build or test was executed.** The Android CI run for `93dff4e` stayed in `queued` for more than 30 minutes. The machine has no Gradle and the original package had no wrapper.
- **iOS build is unverified.** `ios-ci.yml` must be started manually and needs a macOS runner.
- **No device or emulator run.** All UI statements come from code reading, not from screenshots.
- **No live Supabase or Cloudflare call was made.** Edge Function and SQL were reviewed statically.

## Release verdict

Code quality is close to release-ready. The release gates that fail are process gates, not code gates:
builds/tests were not executed, and a real-device order was not placed.

Before launch:
1. Get GitHub Actions running (runner quota) or run `./gradlew :composeApp:testDebugUnitTest :composeApp:assembleDebug` locally.
2. Run the iOS workflow once.
3. Follow the README launch list (replace placeholder WhatsApp number, disable public sign-ups, set Edge secrets).
4. Place one real test order end to end.
