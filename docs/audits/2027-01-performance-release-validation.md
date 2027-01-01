# PR #10 Release Gate Validation Report (`amiraq1/jawharat-alarab`)

- **Date (UTC):** 2027-01-01T18:37:00Z
- **Decision:** **`NO-GO`** (Gates 2, 3, and strict staging A-vs-B Gate 5 are `BLOCKED` due to missing Cloudflare Pages deployment credentials / staging Supabase environment).
- **PR Audited:** https://github.com/amiraq1/jawharat-alarab/pull/10
- **Base Ref / SHA:** `audit/order-integrity` (`e6760091538bb162c2eaf0adc9be462dcb6765a4`)
- **Head Ref / SHA:** `perf/web-optimization` (`e7fcac657e5eb667247292fa60f4ce5ef6acc15d`)
- **Current `origin/main` SHA:** `1123568b40881dda3628942766022f81180ed302` (`audit/order-integrity` is already an ancestor of `origin/main`; recommended PR #10 base is `main`).
- **Evidence Branch:** `audit/perf-evidence` (`perf/web-optimization` was not modified).

## Gate Summary

| Gate | Result | Claim Status | Evidence Path |
|---|---|---|---|
| Gate 1: Git and PR state | `PASS` | `OBSERVED` | `docs/audits/evidence/gate1_git_pr.txt` |
| Gate 2: Two comparable deployments (A & B) | `BLOCKED` | `OBSERVED` | `docs/audits/evidence/gate2_3_blockers.txt` |
| Gate 3: Staging Supabase integration (on B) | `BLOCKED` | `OBSERVED` | `docs/audits/evidence/gate2_3_blockers.txt` |
| Gate 4: Headers and CSP (on Preview alias) | `PASS` (with findings) | `OBSERVED` | `docs/audits/evidence/gate4_headers.txt`, `docs/audits/evidence/gate4_csp_runtime.txt` |
| Gate 5: Performance A vs B (5x alternating on staging) | `BLOCKED` (strict A vs B) | `OBSERVED` (supplementary 3x Prod vs Preview) | `docs/audits/evidence/gate5_lighthouse_summary.txt` |
| Gate 6: Visual and accessibility regression | `PASS` | `OBSERVED` | `docs/audits/evidence/gate6_visual_diff.txt` |
| Gate 7: Tests and CI | `PASS` | `OBSERVED` | `docs/audits/evidence/gate7_tests.txt` |

## Key Findings & Defects by Severity
- **Blocker:** Cannot deploy immutable hash deployments A (`e676009`) and B (`e7fcac6`) with a shared staging Supabase project (`wrangler` / `CLOUDFLARE_API_TOKEN` / staging `SUPABASE_*` not available in environment).
- **Medium (Target missed / Caching):** `hero-640.webp`, `hero-960.webp`, `hero.webp`, and `p1..p5.webp` are not content-hashed; `/assets/*` uses `Cache-Control: public, max-age=86400, stale-while-revalidate=604800`, which can serve stale images for up to ~8 days after an overwrite. Recommend content-hashed image filenames.
- **Medium (CSP):** `script-src` retains `'unsafe-inline'` because `DEFAULT_CONFIG` is textually replaced in `web/index.html`; `functions/_middleware.js` nonce-based CSP is deferred to a follow-up.
- **Medium (TBT Target):** Preview mobile median TBT was `493 ms` (target `<= 200 ms`), though down 56% from Production (`1,129 ms`).
- **Low (PR Base):** PR #10 targets `audit/order-integrity` (`e676009`), which is already merged into `origin/main` (`1123568`). Changing PR #10 base to `main` brings only the 10 PR #10 files cleanly.
- **Note (INP):** Field INP is `NOT_RUN` (no RUM data); lab TBT is not INP.
