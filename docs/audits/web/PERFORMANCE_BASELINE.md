# Web Performance Baseline — Jawharat Al-Arab Storefront

- **Date (UTC):** 2027-01-01T18:21:18Z
- **OS:** Microsoft Windows 11 Pro
- **Browser:** Chromium `161.0.8219.4` (Playwright) / Google Chrome Headless (Lighthouse `13.9.1`)
- **Production URL:** `https://jawharat-alarab.amnabd.com/` (base `audit/order-integrity`)
- **PR #10 Preview URL:** `https://perf-web-optimization.jawharat-alarab-amnabd.pages.dev/` (`perf/web-optimization` @ `e7fcac657e5eb667247292fa60f4ce5ef6acc15d`)
- **Follow-up Branch:** `perf/web-optimization-followup`
- **Repetitions:** 3 runs per profile; medians reported.

## Lighthouse Lab Medians (Cold Cache)

| Target | Profile | Score | LCP | FCP | CLS | TBT | Transfer | Requests |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| Production (`jawharat-alarab.amnabd.com`) | Mobile | 52 | 4,137 ms | 4,137 ms | 0.0479 | 1,129 ms | 322.2 KB | 19 |
| PR #10 Preview (`e7fcac6`) | Mobile | 88 | 1,356 ms | 1,129 ms | 0 | 493 ms | 222.4 KB | 12 |
| Production (`jawharat-alarab.amnabd.com`) | Desktop | 93 | 1,241 ms | 1,241 ms | 0.0515 | 0 ms | 321.5 KB | 19 |
| PR #10 Preview (`e7fcac6`) | Desktop | 96 | 434 ms | 404 ms | 0.0392 | 0 ms | 239.4 KB | 12 |

## Playwright Controlled Network Benchmarks (3 runs median)

| Target | Profile | Cache | TTFB | FCP | LCP | CLS | Long Tasks | Transfer |
|---|---|---|---:|---:|---:|---:|---:|---:|
| Production | Mobile 390px Slow-4G (1.6Mbps/150ms) + 4x CPU | Cold | 310 ms | 4,716 ms | 6,212 ms | 0.1335 | 5,889 ms | 87.8 KB |
| Production | Mobile 390px Slow-4G + 4x CPU | Warm | 444 ms | 2,672 ms | — | — | — | 21.2 KB |
| PR #10 Preview | Mobile 390px Slow-4G (1.6Mbps/150ms) + 4x CPU | Cold | 484 ms | 3,548 ms | 3,548 ms | 0.0505 | 926 ms | 179.5 KB |
| PR #10 Preview | Mobile 390px Slow-4G + 4x CPU | Warm | 155 ms | 716 ms | — | — | — | 0.3 KB |
| Production | Desktop 1280px Broadband | Cold | 168 ms | 1,008 ms | 1,008 ms | 0.0356 | 448 ms | 87.8 KB |
| PR #10 Preview | Desktop 1280px Broadband | Cold | 217 ms | 596 ms | 716 ms | 0.0177 | 62 ms | 212.8 KB |

## Asset Inventory (`web/` on `perf/web-optimization-followup`)
- `web/index.html`: 90,137 B
- `web/mobile.css`: 10,895 B
- `web/assets/tailwind.345d98f3.css`: 21,091 B
- `web/assets/cairo-v31-arabic.woff2`: 30,896 B
- `web/assets/cairo-v31-latin.woff2`: 33,820 B
- `web/assets/hero-640.webp`: 29,352 B | `hero-960.webp`: 45,996 B | `hero.webp`: 63,380 B
- `web/assets/p1.webp`..`p5.webp`: 10,222 B / 9,758 B / 16,128 B / 15,332 B / 6,226 B
