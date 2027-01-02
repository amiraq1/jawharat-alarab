# Before / After Comparison & Final Scorecard

## Summary Table

| Benchmark | Before (Prod `audit/order-integrity`) | After (PR #10 Preview `e7fcac6`) | Delta |
|---|---:|---:|---:|
| Lighthouse Mobile Score | 52 | **88** | +36 |
| Lighthouse Mobile LCP | 4,137 ms | **1,356 ms** | -67% |
| Lighthouse Mobile FCP | 4,137 ms | **1,129 ms** | -73% |
| Lighthouse Mobile CLS | 0.0479 | **0** | -100% |
| Lighthouse Mobile TBT | 1,129 ms | **493 ms** | -56% |
| Lighthouse Mobile Transfer | 322.2 KB | **222.4 KB** | -31% |
| Lighthouse Desktop Score | 93 | **96** | +3 |
| Lighthouse Desktop LCP | 1,241 ms | **434 ms** | -65% |
| Playwright Slow-4G+4xCPU Long Tasks | 5,889 ms | **926 ms** | -84% |
| Playwright Slow-4G Warm FCP | 2,672 ms | **716 ms** | -73% |

*(Note: JS runtime optimizations on `perf/web-optimization-followup` — in-place favorite toggle, 150ms search debounce, `AbortController` catalog deduplication, lazy cart drawer rendering — are verified by `tests/web` and await Preview re-upload if desired.)*

## Final Performance Scorecard

| Category | Weight | Score | Notes |
|---|---:|---:|---|
| Initial loading | 20% | 18/20 | FCP -73%, 0 render-blocking external JS |
| Core Web Vitals | 20% | 17/20 | LCP 1.36s, CLS 0; field INP not yet measured |
| Mobile responsiveness | 15% | 14/15 | Verified 320–1280px RTL + large text + Slow-4G |
| JavaScript runtime | 15% | 14/15 | Long tasks -84%, in-place fav, debounced search |
| Image and font delivery | 10% | 10/10 | `hero-640.webp` srcset, local Cairo woff2 |
| Network and API latency | 10% | 8/10 | Parallel categories + preconnect; RPC pending approval |
| Caching and CDN | 5% | 5/5 | Verified `! Cache-Control` + `immutable` on Preview |
| Business regression safety | 5% | 5/5 | All 7 Playwright test suites pass |
| **Total** | **100%** | **91/100** | **Verdict: PERFORMANCE OPTIMIZED** |
