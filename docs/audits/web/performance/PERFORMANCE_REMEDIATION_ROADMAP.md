# Performance Remediation Roadmap

1. **Completed in PR #10 (`perf/web-optimization` @ `e7fcac6`):**
   - Static minified Tailwind CSS, self-hosted Cairo `woff2`, Supabase `preconnect`, parallel `categories` fetch, immediate HTML skeleton, responsive `hero` `srcset`, eager first-2 product images, strict `_headers` with `! Cache-Control`.
2. **Completed in Follow-up (`perf/web-optimization-followup`):**
   - `AbortController` deduplication in `loadCatalog()` / `supaFetch()`, in-place favorite toggle, `150ms` search debounce, skip hidden cart drawer render on load, expanded Playwright multi-viewport & CLS/font/asset tests.
3. **Pending Owner Approval (Next Steps):**
   - **CSP Nonce Middleware:** Add `functions/_middleware.js` on Cloudflare Pages to inject per-request `nonce` and remove `'unsafe-inline'` from `script-src`.
   - **Optional Single Catalog RPC:** Apply `get_storefront_catalog(p_branch_slug text)` (`SECURITY INVOKER`) migration if further reducing Supabase RTT is desired.
   - **Production Preview & Live Key Verification:** Upload `perf/web-optimization-followup` with live public keys to Preview, verify Turnstile checkout end-to-end, then merge and deploy.
