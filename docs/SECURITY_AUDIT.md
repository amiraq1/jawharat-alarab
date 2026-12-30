# Security Audit

Method: static code review of client, Edge Function, SQL schema and workflows. No penetration test was run. No production credentials were used. No secret values are reproduced here.

## Controls already in place (verified in code)

- **Order RPC is service-role only.** `place_order` and `build_order_response` are revoked from `PUBLIC, anon, authenticated` and granted only to `service_role` (`001_initial_schema.sql`). README gives a verification query.
- **RLS on every table.** Public read only for active catalog rows; writes are gated by `is_admin()` or `is_branch_staff(branch_id)`; `orders` and `order_items` are readable only by branch staff; guests have no direct table access.
- **Atomic, idempotent order RPC.** Advisory lock on `request_id`, `SELECT ... FOR UPDATE` on variants, server-side price calculation, stock check and decrement in one transaction.
- **Strict status machine.** Trigger blocks reopening cancelled orders, editing delivered orders, and invalid transitions; cancellation restocks items.
- **Turnstile is fail-closed.** Missing secret, missing token, failed or mismatched hostname are all rejected. `idempotency_key` is not sent to Cloudflare. The `disabled_dev_only` bypass logs a warning.
- **Input validation.** Edge validates UUIDs, fulfillment, item count and quantity. SQL validates phone (Iraqi format), name length, address length, delivery area ownership, stock, and quantity limits again.
- **Rate limit.** 5 requests per 60 s per client IP in the Edge Function.
- **No secrets in repository.** Only `local.properties.example` with placeholders; `.gitignore` excludes `local.properties`, keystores and `*.jks`.
- **Transport.** All endpoints are HTTPS; release build applies R8.

## Findings

### S1 — Missing `TURNSTILE_ALLOWED_HOSTNAME` was not enforced (Medium) — FIXED
- Component: `supabase/functions/place-order/index.ts`
- Evidence: the hostname check ran only `if (expectedHost && ...)`. If the secret was omitted, tokens from any hostname were accepted.
- Exploitability: only if operator forgets the secret; a token minted on another site would pass.
- Fix: in `turnstile` mode a missing `TURNSTILE_ALLOWED_HOSTNAME` now returns 503 `CAPTCHA_MISCONFIGURED` before calling Cloudflare.
- Verification: deploy the function without the secret and submit a valid token — expect `CAPTCHA_MISCONFIGURED`; then set it and retry — expect success.

### S2 — Android cloud backup includes saved orders (Medium) — OPEN
- Component: `composeApp/src/androidMain/AndroidManifest.xml`
- Evidence: `android:allowBackup="true"` with no `dataExtractionRules`. `LocalStore` keeps order tracking tokens, totals and phone-independent order refs in SharedPreferences.
- Impact: local order tokens are copied into the user's Google backup. Low practical risk (owner's own backup), but unnecessary exposure.
- Remediation: set `android:allowBackup="false"` or add `android:dataExtractionRules` excluding the settings file. Not changed here because it changes user backup behavior.
- Verification: `adb backup` or inspect backup rules after the change.

### S3 — Rate limit state is per instance and in memory (Medium) — OPEN, accepted
- Component: `supabase/functions/place-order/index.ts`
- Evidence: `ipHits = new Map()` inside the isolate. Edge instances scale out and cold-start, so limits are approximate.
- Impact: a distributed attacker can exceed 5/min per IP. Turnstile stays the primary bot control.
- Remediation: move counters to a Postgres table or Redis if abuse appears.
- Verification: send 6 requests from one IP to one warm instance — the 6th returns 429.

### S4 — Telegram call could delay the order response (Low) — FIXED
- Evidence: `fetch(...)` had no timeout; a slow Telegram API blocked the response after the order was committed.
- Fix: `AbortSignal.timeout(5000)`; the order response is returned regardless.

### S5 — Unknown SQL errors returned HTTP 400 (Low) — FIXED
- Evidence: any RPC error mapped to `ORDER_REJECTED` with status 400, hiding server faults from monitoring.
- Fix: mapped validation codes stay 400; unmapped errors return 500.

### S6 — `get_order_by_token` has no rate limit (Low) — OPEN, accepted
- Evidence: RPC granted to `anon`; lookup needs `order_code` + UUID v4 `tracking_token` (122 random bits).
- Impact: brute force is infeasible. No DB sleep is used, so no pool-exhaustion vector.
- Remediation: add a gateway rate limit only if abuse logs show it.

### S7 — Edge Function is deployed with `--no-verify-jwt` (Info)
- Required for guest checkout. Protected by Turnstile, validation, rate limit, and the RPC being service-role only. Documented in README.

### S8 — Operational settings outside the repo (Info)
- Supabase Auth public sign-ups must be disabled (README step 4).
- RLS and grants must be verified on the live project with the README query.
- The seed WhatsApp number `9647800000000` is a placeholder; replace before launch.

### S9 — Supply chain (Info)
- Dependencies are pinned. `.github/dependabot.yml` now reports updates monthly.
- `gradle-wrapper.jar` was fetched from the official Gradle repository at tag `v8.10.2` (43,583 bytes). You can re-verify it with `gradle wrapper` locally.

## Dependency and configuration checks

- No `eval`, no raw SQL string building in the client, no WebView JS bridge accepting arbitrary calls: `TurnstileJsBridge` exposes only `onVerified`, `onExpired`, `onFailed`; R8 keeps them; `onRelease` removes the bridge and destroys the WebView.
- Turnstile HTML is built from a compile-time site key, not from user input.
- `proguard-rules.pro` keeps full Ktor/Supabase packages (size cost, not a security issue).
