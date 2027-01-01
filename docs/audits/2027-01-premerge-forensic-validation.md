# Pre-Merge Forensic Validation Report — PR #10 (`amiraq1/jawharat-alarab`)

- **Audit Date (UTC):** 2027-01-01T19:11:00Z
- **PR Audited:** https://github.com/amiraq1/jawharat-alarab/pull/10 (`perf/web-optimization` ← `audit/order-integrity`)
- **Audited Head SHA (`B`):** `e7fcac657e5eb667247292fa60f4ce5ef6acc15d`
- **Audited Base SHA (`A`):** `e6760091538bb162c2eaf0adc9be462dcb6765a4`
- **Current `origin/main` SHA:** `1123568b40881dda3628942766022f81180ed302`
- **Evidence Branch:** `audit/perf-evidence`

## Executive Decision

- **MERGE DECISION:** **`NO-GO FOR MERGE`**
  - Gate 4 (Cloudflare Preview + Supabase Staging integration) is `BLOCKED — STAGING INTEGRATION NOT VERIFIED` (the existing Preview alias runs in Local Demo mode without Supabase).
  - Gate 5 (`TBT`) fails the `<= 200 ms` target (B median `500 ms`, range `80–862 ms` overlapping A's `557–1,764 ms`) without an explicit owner waiver of `TBT` as deferred technical debt.
- **PRODUCTION DEPLOYMENT DECISION:** **`NO-GO FOR PRODUCTION DEPLOYMENT`**

## Repository Integrity

Verified via `docs/audits/evidence/forensic_git_before.txt` and `docs/audits/evidence/forensic_git_after.txt`:
- `refs/heads/main`: `1123568b40881dda3628942766022f81180ed302` (unchanged)
- `refs/heads/perf/web-optimization`: `e7fcac657e5eb667247292fa60f4ce5ef6acc15d` (unchanged)
- PR #10: `OPEN`, `MERGEABLE`, Base `audit/order-integrity`, Head `perf/web-optimization` (unchanged)
- Only `refs/heads/audit/perf-evidence` was updated.

## Gate Results

| Gate | الحالة | الدليل | المخاطر المتبقية |
|---|---|---|---|
| Gate 4 (Cloudflare Preview + Supabase Staging) | `BLOCKED — STAGING INTEGRATION NOT VERIFIED` | `docs/audits/evidence/gate4_headers.txt`, `docs/audits/evidence/gate4_csp_runtime.txt` | Preview alias (`perf-web-optimization.jawharat-alarab-amnabd.pages.dev`) runs in Local Demo mode; live Supabase Staging integration, auth, and checkout were not tested. `script-src` retains `'unsafe-inline'`. |
| Gate 5 (Lighthouse & Chrome Traces, Local Demo) | `PARTIAL — TBT TARGET NOT SATISFIED / VARIABILITY REQUIRES ANALYSIS` | `docs/audits/evidence/forensic_gate5_analysis.json`, `docs/audits/evidence/gate5/summary.json` | B median `TBT = 500 ms` (`> 200 ms` target); range `80–862 ms` overlaps A (`557–1,764 ms`) due to host CPU `benchmarkIndex` swings (`472–1512`). |
| Gate 6 (Visual & Pixel Diff A vs B) | `PARTIAL` | `docs/audits/evidence/forensic_gate6_bounds.json`, `docs/audits/evidence/gate6/manifest.json` | `350` diff pixels outside Hero in `<select id="sortSelect">` across all 6 viewports due to `@tailwind base` / `mobile.css` font rule ordering (harmless, explained). |
| Gate 7 (CI & Automated Tests) | `PASS — LIMITED` (Mocked Playwright) | `docs/audits/evidence/gate7_tests.txt`, GitHub Actions Run `53178006289` (Job `164674986101`) | `web-playwright` tests mocked REST endpoints only (`2027-01-01T18:07:53Z`, `SUCCESS`); does not verify Supabase integration or Lighthouse budgets. |

## Raw Evidence (Relative Repository Paths)

- Git & CI State: `docs/audits/evidence/forensic_git_before.txt`, `docs/audits/evidence/forensic_git_after.txt`, `docs/audits/evidence/gate1_git_pr.txt`
- Gate 4 Headers & Runtime: `docs/audits/evidence/gate4_headers.txt`, `docs/audits/evidence/gate4_csp_runtime.txt`
- Gate 5 Lighthouse JSONs & Traces: `docs/audits/evidence/gate5/lh-A-1.json`..`lh-A-5.json`, `docs/audits/evidence/gate5/lh-B-1.json`..`lh-B-5.json`, `docs/audits/evidence/gate5/lh-A-1-0.trace.json`..`lh-B-5-0.trace.json`, `docs/audits/evidence/gate5/summary.json`, `docs/audits/evidence/forensic_gate5_analysis.json`
- Gate 6 Visuals & Pixel Diffs: `docs/audits/evidence/gate6/A_*.png`, `docs/audits/evidence/gate6/B_*.png`, `docs/audits/evidence/gate6/diff_*.png`, `docs/audits/evidence/gate6/manifest.json`, `docs/audits/evidence/forensic_gate6_bounds.json`
- Gate 7 & Privacy: `docs/audits/evidence/gate7_tests.txt`, `docs/audits/evidence/forensic_privacy_audit.txt`, `docs/audits/evidence/SHA256SUMS`

## Performance Analysis (Gate 5 Raw JSON & Traces)

### TBT & Longest Long Tasks (from `forensic_gate5_analysis.json`)

| Run | TBT (ms) | أطول مهمة (ms) | المصدر | المرحلة | الملاحظة |
|---|---:|---:|---|---|---|
| A-1 | 1,764 | 1,713 | `https://cdn.tailwindcss.com/3.4.17` | Pre-LCP (`4089ms`, `LCP=4935ms`) | `Bench=472`, `EvaluateScript` + `Layout` (244ms) |
| A-2 | 698 | 1,177 | `https://cdn.tailwindcss.com/3.4.17` | Around FCP/LCP (`3673ms`) | `Bench=697`, `ParseHTML` (294ms) + `Layout` (238ms) |
| A-3 | 780 | 1,098 | `https://cdn.tailwindcss.com/3.4.17` | Around FCP/LCP (`3792ms`) | `Bench=894`, `ParseHTML` (274ms) + `Layout` (177ms) |
| A-4 | 557 | 932 | `https://cdn.tailwindcss.com/3.4.17` | Around FCP/LCP (`3562ms`) | `Bench=1512`, `Warn=0` |
| A-5 | 598 | 2,269 | `https://cdn.tailwindcss.com/3.4.17` | Pre-LCP (`3862ms`, `LCP=5372ms`) | `Bench=530`, `Warn=1` |
| B-1 | 521 | 575 | `/` (HTML + inline script/layout) | Between FCP (`1076ms`) & LCP (`1826ms`) | `Bench=566`, `Warn=1` |
| B-2 | 439 | 438 | `/` (HTML + initial layout) | Between FCP (`1068ms`) & LCP (`1818ms`) | `Bench=728`, trace `Layout` 179.4ms + `Style` 34.7ms |
| B-3 | 862 | 616 | `/` (HTML + inline script/layout) | Between FCP (`1080ms`) & LCP (`1830ms`) | `Bench=858`, `Warn=1` |
| B-4 | 500 | 498 | `/` (HTML + inline script/layout) | Between FCP (`1066ms`) & LCP (`1816ms`) | `Bench=789`, `Warn=1` |
| B-5 | 80 | 265 | `/` (HTML + inline script/layout) | Pre-LCP (`931ms`, `FCP=1065ms`) | `Bench=1436`, `Warn=0` |

### Variability Analysis
- **A TBT:** Median `698 ms`, Range `557–1,764 ms`, MAD `100 ms` (`benchmarkIndex` `472–1,512`, MAD `197`).
- **B TBT:** Median `500 ms`, Range `80–862 ms`, MAD `61 ms` (`benchmarkIndex` `566–1,436`, MAD `69`).
- **Root Cause:** Host CPU contention shifted Lighthouse's `benchmarkIndex` ~3× (`472–1,512`), triggering `runWarnings` on 8/10 runs. When `benchmarkIndex` was high (`B-5`: `1436`), TBT was `80 ms`; under host contention (`B-1..B-4`: `566–858`), initial `Style`/`Layout` tasks exceeded `50 ms` between FCP and LCP. Because A and B TBT ranges overlap, no isolated TBT improvement is claimed.

### CLS Forensic Analysis
- Every B run (`B-1..B-5`) recorded one `LayoutShift` event (`score = 0.0223`, `impactedNodes` shifting from `[165, 295, 210, 82]` → `[141, 259, 234, 82]` and `[165, 331, 210, 82]` → `[141, 295, 234, 82]`), caused by the Hero headline text reflowing ~36px when `cairo-v31-arabic.woff2` swaps (`font-display: swap`). On `B-1` and `B-3`, `CLS` reported `0` because the shift fell within the trace's `hadRecentInput` window; on `B-2/4/5` it scored `0.0223` (`<= 0.1`).

## Visual Validation (Gate 6)

| Viewport | نسبة الاختلاف | داخل Hero | خارج Hero | النتيجة |
|---|---:|---:|---:|---|
| `320x720` | 0.17% | 46 px (0.0200%) | 350 px (0.1519%, `<select id="sortSelect">`) | `PARTIAL` |
| `375x812` | 0.14% | 65 px (0.0213%) | 350 px (0.1149%, `<select id="sortSelect">`) | `PARTIAL` |
| `390x844` | 0.13% | 79 px (0.0240%) | 350 px (0.1063%, `<select id="sortSelect">`) | `PARTIAL` |
| `768x1024` | 0.05% | 58 px (0.0074%) | 350 px (0.0445%, `<select id="sortSelect">`) | `PARTIAL` |
| `1280x800` | 0.03% | 0 px (0.0000%) | 350 px (0.0342%, `<select id="sortSelect">`) | `PARTIAL` |
| `1440x900` | 0.03% | 0 px (0.0000%) | 350 px (0.0270%, `<select id="sortSelect">`) | `PARTIAL` |

- `overflow: false` across all 6 viewports and `200%` text zoom on `320x720`; `dir="rtl"` preserved.

## Staging Integration (Gate 4)
- Tested Preview alias: `https://perf-web-optimization.jawharat-alarab-amnabd.pages.dev/`.
- Actual mode observed: `وضع المعاينة المحلي — ربط Supabase` (Local Demo mode, 0 Supabase API requests).
- Therefore, Supabase Staging integration, real catalog/image loading from Supabase Storage, auth, and checkout submission are **`BLOCKED — STAGING INTEGRATION NOT VERIFIED`**.

## Privacy Audit
- `forensic_privacy_audit.txt`: `MATCH_COUNT: 0` for `C:/Users/`, `C:\Users\`, `/Users/`, `file://`, `service_role`, and JWT tokens (`eyJhbGciOi`) across `docs/audits/**/*.{md,txt,json}`.

## Remaining Risks
1. **Unverified Supabase Live/Staging Integration:** No Preview deployment connected to Supabase was tested.
2. **TBT Variability & Target Miss:** B median TBT `500 ms` (> `200 ms` target), overlapping A's range.
3. **Unhashed Image Assets:** `hero-*.webp` and `p1..p5.webp` can be cached stale up to ~8 days (`stale-while-revalidate=604800`).
4. **CSP `'unsafe-inline'`:** Retained in `script-src` and `style-src`.

## Final Recommendation
1. **`MERGE DECISION`:** **`NO-GO FOR MERGE`** (requires either a Supabase-connected Preview verification + explicit owner acceptance of TBT as deferred debt, or resolving TBT & Staging verification first).
2. **`PRODUCTION DEPLOYMENT DECISION`:** **`NO-GO FOR PRODUCTION DEPLOYMENT`**.
