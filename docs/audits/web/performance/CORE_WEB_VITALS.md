# Core Web Vitals Analysis

- **LCP (Target ≤ 2.5s):**
  - LCP element: `#heroSection > img` (`hero-640.webp` on mobile 390px, `hero.webp` on desktop).
  - Production Mobile Lighthouse LCP: 4,137 ms -> PR #10 Preview: **1,356 ms** (meets ≤ 2.5s target).
  - Under Slow-4G + 4x CPU (Playwright): Production 6,212 ms -> Preview 3,548 ms (cold) / ~716 ms FCP (warm).
- **INP (Target ≤ 200ms) & Lab TBT:**
  - Field INP is not measured without RUM. Lab TBT dropped from 1,129 ms to 493 ms on Preview (and 0 ms in local compressed testing).
  - Follow-up fixes on `perf/web-optimization-followup` eliminate full-grid rebuilds on favorite toggle and debounce search input (150ms) to keep interaction latency low.
- **CLS (Target ≤ 0.1):**
  - Mobile Lighthouse CLS: 0.0479 -> **0** on Preview.
  - Slow-4G Playwright CLS: 0.1335 (above 0.1 on Prod) -> **0.0505** on Preview.
  - `#loadingBanner` is rendered immediately from HTML before JS executes, preventing layout jumps when catalog loads.
