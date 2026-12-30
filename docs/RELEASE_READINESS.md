# Release Readiness

Assessment date: 2026-12-30. Version: v1.6 plus this pass's hardening (uncommitted until pushed).

## Gate results

| Gate | Status | Evidence |
|---|---|---|
| 1. Repository integrity | PASS | Clean git repo; no secrets; `.gitignore` covers `local.properties`, keystores, build dirs; wrapper added |
| 2. Architecture and code quality | PASS | Small layered codebase; findings are minor (see ARCHITECTURE_AUDIT) |
| 3. Functional correctness | NOT VERIFIED | No build, no device run, no live backend call |
| 4. Security verification | PASS (static) | Fail-closed Turnstile incl. hostname, service-role-only RPC, RLS reviewed; open items S2/S3/S6 are low-to-medium with mitigations |
| 5. Database integrity | PASS (static) | Constraints, indexes, atomic RPC, status trigger reviewed; live DB not inspected |
| 6. Responsive design | NOT VERIFIED | Layout checked by code only; small-screen clipping fixed; no screenshots |
| 7. Performance verification | NOT VERIFIED | Parallel load change made; no measurement |
| 8. SEO and accessibility | N/A / PARTIAL | App has no SEO surface; accessibility gaps listed (contrast U4, no TalkBack test) |
| 9. Automated tests | BLOCKED | 10 unit tests exist; CI run never started; no results |
| 10. Production build and deployment | BLOCKED | Release R8 build not executed; no signing config in repo; iOS never built |

## Blocking items before production

1. Execute the Android CI workflow (or run `./gradlew :composeApp:testDebugUnitTest :composeApp:assembleDebug :composeApp:assembleRelease` locally) and confirm all 10 tests pass.
2. Execute the iOS workflow once.
3. Complete the README launch checklist on the real project:
   - run `001_initial_schema.sql`;
   - confirm `place_order` returns `false, false` for `anon` / `authenticated`;
   - replace the placeholder WhatsApp number;
   - disable public sign-ups;
   - set Edge secrets including `TURNSTILE_ALLOWED_HOSTNAME` (now mandatory);
   - deploy `place-order`.
4. Place one real order on a phone and verify: Telegram alert, order row, tracking status refresh.

## Non-blocking known risks

- Rate limiting is per Edge instance (in-memory).
- Saved orders participate in Android cloud backup.
- No app icon (default Android icon appears on the launcher).
- Release APK is unsigned in CI; signing must be done with a local keystore (not committed).
- Gold price text contrast is below WCAG AA.
- No in-app admin; staff use Supabase dashboard.

## Deployment notes

- Turnstile hostname check is now fail-closed: if `TURNSTILE_ALLOWED_HOSTNAME` is missing, orders fail with `CAPTCHA_MISCONFIGURED` (Arabic message shown). Set it before deploying the updated function.
- `TURNSTILE_BASE_URL` defaults to `https://jawharatalarab.app`; it must match the Turnstile Allowed Hostnames entry.
- GitHub Actions secrets needed: `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TURNSTILE_SITE_KEY`; optional variable `TURNSTILE_BASE_URL`.
