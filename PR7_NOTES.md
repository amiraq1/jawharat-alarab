# PR #7 — Server-Side Price & Delivery Fee Guard (`expected_total_iqd`)

## Files Included
1. `supabase/migrations/003_price_guard.sql` — Drops the 8-arg `place_order` overload (avoiding PostgREST PGRST203 ambiguity), adds `p_expected_total_iqd INTEGER DEFAULT NULL`, raises `PRICE_CHANGED:<actual_total>` before inserting orders or decrementing stock if `v_total <> p_expected_total_iqd`, and re-enforces `service_role`-only execution.
2. `supabase/functions/place-order/index.ts` — Validates optional `expected_total_iqd`, passes `p_expected_total_iqd` to `place_order`, maps `PRICE_CHANGED` to HTTP `409` with `{ error: "PRICE_CHANGED", actual_total_iqd }`, and rejects mismatched `Origin` headers with `403 FORBIDDEN_ORIGIN`.
3. `web/index.html` — Sends `expected_total_iqd` on live checkout; on `PRICE_CHANGED`, rotates `pendingRequestId`, reloads the live catalog (`syncCartWithCatalog`), closes checkout, opens the updated cart drawer, and prompts the customer to review and confirm again.

## Deploy Order
1. Apply migration `003_price_guard.sql` via `supabase db push` (or SQL Editor).
2. Redeploy Edge Function:
   ```bash
   supabase functions deploy place-order --no-verify-jwt
   ```
3. Deploy updated `web/index.html` to Cloudflare Pages (after filling public `SUPABASE_ANON_KEY` and `TURNSTILE_SITE_KEY` in `DEFAULT_CONFIG`).
4. Optional Android follow-up: add `expectedTotalIqd: Int?` (`@SerialName("expected_total_iqd")`) to `PlaceOrderRequest` and map `PRICE_CHANGED` to the same refresh + re-confirm flow added in PR #6.
