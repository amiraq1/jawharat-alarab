# Checkout & Business Logic Regression

Verified via `tests/web` (`npm test`) after all edits:
- `order_integrity.spec.mjs`:
  - `PASS: Test 1 (request_id preserved across cart edit & reload after attempted submit)`
  - `PASS: Test 2 (REQUEST_ID_CONFLICT shows existing order code and requires explicit choice)`
  - `PASS: Test 3 (settings panel removed and ja_web_config ignored)`
- `pricing.spec.mjs`:
  - `PASS: Web variant pricing & sorting (all 5 cases + asc/desc)`
- `ux_perf.spec.mjs`:
  - `PASS: RTL 320px large-text & states (mocked catalogLoadMs=246, restRequests=4)`
  - `PASS: Offline/connection failure fail-closed outage banner`
  - `PASS: Multi-viewport (320/360/390/1280) assets, Cairo font, hero srcset, CLS<=0.1 & in-place fav/search`
- Turnstile, `expected_total_iqd`, `req_id` idempotency, and fail-closed outage handling remain untouched. No real orders were placed.
