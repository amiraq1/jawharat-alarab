# Lighthouse Analysis

## Mobile (3x Median)
- **Production:** Score 52 | LCP 4,137 ms | FCP 4,137 ms | CLS 0.0479 | TBT 1,129 ms | 322.2 KB | 19 requests.
  - Primary bottleneck: `https://cdn.tailwindcss.com/3.4.17` (127 KB transfer, 407 KB JS) compiling CSS on the main thread, blocking FCP/LCP and causing 1,129 ms TBT.
- **PR #10 Preview (`e7fcac6`):** Score 88 | LCP 1,356 ms (-67%) | FCP 1,129 ms (-73%) | CLS 0 | TBT 493 ms (-56%) | 222.4 KB (-31%) | 12 requests.
  - `bootup-time` breakdown on Preview run 3 showed JS scripting = 78 ms, parse/compile = 17.8 ms; remaining 493 ms TBT was initial layout/paint under 4x CPU throttling.

## Desktop (3x Median)
- **Production:** Score 93 | LCP 1,241 ms | FCP 1,241 ms | CLS 0.0515 | TBT 0 ms | SI 1,340 ms | 321.5 KB | 19 requests.
- **PR #10 Preview (`e7fcac6`):** Score 96 | LCP 434 ms (-65%) | FCP 404 ms (-67%) | CLS 0.0392 | TBT 0 ms | SI 1,851 ms | 239.4 KB | 12 requests.
