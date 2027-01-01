# PR #10 Release Gate Validation Report (`amiraq1/jawharat-alarab`)

- **Date (UTC):** 2027-01-01T18:56:30Z
- **Decision:** **`CONDITIONAL GO`** (Staging environment permanently waived by owner decision: `Gate 3: WAIVED BY OWNER — NOT TESTED`; all verifiable gates pass with zero critical defects; missed targets documented below).
- **PR Audited:** https://github.com/amiraq1/jawharat-alarab/pull/10
- **Base Ref / SHA (A):** `audit/order-integrity` (`e6760091538bb162c2eaf0adc9be462dcb6765a4`)
- **Head Ref / SHA (B):** `perf/web-optimization` (`e7fcac657e5eb667247292fa60f4ce5ef6acc15d`)
- **Current `origin/main` SHA:** `1123568b40881dda3628942766022f81180ed302`
- **Evidence Branch:** `audit/perf-evidence`

## Gate Summary

| Gate | Result | Claim Status | Evidence Path |
|---|---|---|---|
| Gate 1: Git and PR state | `PASS` | `OBSERVED` | `docs/audits/evidence/gate1_git_pr.txt` |
| Gate 2: Two comparable deployments (A & B) | `PASS (Local SHA Worktrees, Local Demo)` | `OBSERVED` | `docs/audits/evidence/gate5/summary.json`, `docs/audits/evidence/gate6/manifest.json` |
| Gate 3: Staging Supabase integration | `WAIVED BY OWNER — NOT TESTED` | `OBSERVED` | Owner decision (no staging project/files deleted) |
| Gate 4: Headers and CSP (on Preview alias) | `PARTIAL PASS` | `OBSERVED` | `docs/audits/evidence/gate4_headers.txt`, `docs/audits/evidence/gate4_csp_runtime.txt` |
| Gate 5: Performance A vs B (5x paired alternating, 10 runs, Local Demo) | `PASS` (LCP ≤ 2.5s, CLS ≤ 0.1; TBT overlaps) | `OBSERVED` | `docs/audits/evidence/gate5/summary.json`, `docs/audits/evidence/gate5/lh-*.json`, `docs/audits/evidence/gate5/lh-*-0.trace.json` |
| Gate 6: Visual and accessibility regression (A vs B) | `PASS` | `OBSERVED` | `docs/audits/evidence/gate6/manifest.json`, `docs/audits/evidence/gate6/*.png` |
| Gate 7: Tests and CI | `PASS — LIMITED` (Mocked Playwright) | `OBSERVED` | `docs/audits/evidence/gate7_tests.txt`, GitHub Actions `53178006289` |

## Gate 5 — 5x Paired Alternating Lighthouse Runs (Mobile, Local Demo)
Execution order: Round 1 (A→B), Round 2 (B→A), Round 3 (A→B), Round 4 (B→A), Round 5 (A→B).
*Note: Measured on identical SHA-pinned local compressed servers (`e676009` vs `e7fcac6`) in `Local Demo` mode (without Supabase integration).*

| Metric | A (`e676009`) Median [Min–Max] | B (`e7fcac6`) Median [Min–Max] | Ranges Overlap? |
|---|---:|---:|---|
| Performance Score | 60 [41–67] | **87** [79–99] | No (B strictly better) |
| FCP (ms) | 3,972 [3,685–5,372] | **1,068** [1,065–1,080] | No (B strictly better) |
| LCP (ms) | 3,972 [3,685–5,372] | **1,818** [1,815–1,830] | No (B strictly better) |
| Speed Index | 3,972 [3,685–5,372] | **1,408** [1,065–1,884] | No (B strictly better) |
| Transfer (KB) | 335.6 [335.5–335.6] | **199.0** [199.0–199.0] | No (B strictly better) |
| TBT (ms) | 698 [557–1,764] | 500 [80–862] | **Yes (no separation claimed)** |
| CLS | 0 [0–0.0877] | 0.0223 [0–0.0223] | **Yes (both ≤ 0.1)** |

## Missed Targets & Open Follow-ups
- **TBT Target (`<= 200 ms`):** B median `500 ms` (range overlaps with A); follow-up JS runtime optimizations exist on `perf/web-optimization-followup` (PR #11).
- **Hashed Image Filenames:** `hero-640.webp`, `hero-960.webp`, `hero.webp`, `p1..p5.webp` are unhashed (`stale-while-revalidate=604800` can serve stale images for ~8 days).
- **CSP `'unsafe-inline'` in `script-src`:** Deferred to a follow-up (`functions/_middleware.js` nonce or deterministic build-time `sha256`).
- **PR Base:** Change PR #10 base from `audit/order-integrity` (`e676009`) to `main` (`1123568`) before merging if desired.
