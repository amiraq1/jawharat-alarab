# Release Readiness

Assessment date: 2026-12-31. Version: v1.6 plus this pass's hardening (commit `d2679a1`).

## Gate results

| Gate | Status | Evidence |
|---|---|---|
| 1. Repository integrity | PASS | Clean git repo; no secrets; `.gitignore` covers `local.properties`, keystores, build dirs; `gradlew` is mode 100755 in git; `gradle-wrapper.jar` SHA256 matches official Gradle 8.10.2 |
| 2. Architecture and code quality | PASS | Small layered codebase; findings are minor (see ARCHITECTURE_AUDIT); compiles on Android and iOS |
| 3. Functional correctness | PARTIAL | Builds pass, 10/10 unit tests pass, CI green; no device run and no live backend call |
| 4. Security verification | PASS (static) | Fail-closed Turnstile incl. hostname, service-role-only RPC, RLS reviewed; open items S2/S3/S6 are low-to-medium with mitigations |
| 5. Database integrity | PASS (local DB) | Constraints, indexes, atomic RPC, status trigger reviewed; migrations applied to PostgreSQL 16 with auth/storage stubs, 7 behavior checks and 4 concurrency checks (last-item race, same `request_id` race, double cancel, execute privileges) passed (see TESTING_REPORT). Live Supabase DB not inspected |
| 6. Responsive design | NOT VERIFIED | Layout checked by code only; small-screen clipping fixed; no screenshots |
| 7. Performance verification | NOT VERIFIED | Parallel load change made; no measurement |
| 8. SEO and accessibility | N/A / PARTIAL | App has no SEO surface; accessibility gaps listed (contrast U4, no TalkBack test) |
| 9. Automated tests | PASS | `./gradlew :composeApp:testDebugUnitTest`: 10/10 pass; Android CI runs 52911644359 and 52915690410 green |
| 10. Production build and deployment | PASS (build) | Debug APK and unsigned R8 release APK built locally and in CI; iOS simulator framework built (run 52912329463). Test-signed release APK verified with `apksigner` and not installed on a phone yet. Store keystore and upload are not done |

## Blocking items before production

1. Complete the README launch checklist on the real project:
   - run `001_initial_schema.sql`;
   - confirm `place_order` returns `false, false` for `anon` / `authenticated`;
   - replace the placeholder WhatsApp number;
   - disable public sign-ups;
   - set Edge secrets including `TURNSTILE_ALLOWED_HOSTNAME` (now mandatory);
   - deploy `place-order`.
4. Install the signed release APK on an Android phone and place one real order: verify Telegram alert, order row, tracking status refresh, and that R8 kept `TurnstileJsBridge` working.
5. Run the app on iPhone/Xcode (blocked: iOS CI proves build and framework link only).
6. Create a signing keystore (not committed) before a store upload.

## Non-blocking known risks

- Rate limiting is per Edge instance (in-memory).
- No app icon (default Android icon appears on the launcher).
- Release APK is unsigned in CI; signing must be done with a local keystore (not committed). The test-signed APK uses a temporary key and is only for device testing.
- Gold price text contrast is below WCAG AA.
- No in-app admin; staff use Supabase dashboard.

## Deployment notes

- Turnstile hostname check is now fail-closed: if `TURNSTILE_ALLOWED_HOSTNAME` is missing, orders fail with `CAPTCHA_MISCONFIGURED` (Arabic message shown). Set it before deploying the updated function.
- `TURNSTILE_BASE_URL` defaults to `https://jawharatalarab.app`; it must match the Turnstile Allowed Hostnames entry.
- GitHub Actions secrets needed: `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TURNSTILE_SITE_KEY`; optional variable `TURNSTILE_BASE_URL`.
