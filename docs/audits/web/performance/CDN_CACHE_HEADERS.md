# CDN & Cache Headers (`web/_headers`)

Verified directly against Cloudflare Pages Preview (`https://perf-web-optimization.jawharat-alarab-amnabd.pages.dev/`):
- `/` and `/index.html`: `Cache-Control: public, max-age=0, must-revalidate` (ensures config/pricing UI never goes stale).
- `/mobile.css`: `Cache-Control: public, max-age=3600, must-revalidate`.
- `/assets/*`: `Cache-Control: public, max-age=86400, stale-while-revalidate=604800`.
- Content-hashed / versioned assets (`/assets/tailwind.345d98f3.css`, `/assets/cairo-v31-arabic.woff2`, `/assets/cairo-v31-latin.woff2`): detached inherited header via `! Cache-Control` and set `Cache-Control: public, max-age=31536000, immutable`.
- **Warm Cache Impact (Playwright Slow-4G):** Preview warm-reload transfer dropped to `0.3 KB` (vs `21.2 KB` on Production) and FCP dropped to `716 ms` (vs `2,672 ms`).
- **CSP:** Removed `cdn.tailwindcss.com`, `fonts.googleapis.com`, `fonts.gstatic.com`. Deferring `'unsafe-inline'` removal in `script-src` to a follow-up `functions/_middleware.js` nonce implementation per owner decision.
