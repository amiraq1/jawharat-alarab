# Implementation Roadmap

Priorities: P0 breaks launch; P1 blocks reliable operation; P2 quality; P3 polish; P4 future.

## P0 — Security, data loss, app-breaking defects

None open in code after this pass. The earlier P0-class items (build guard for Turnstile site key, `https://` base URL check, fail-closed hostname, admin-only storage writes, duplicate constraint cleanup) are closed.

## P1 — Core functionality and operations

| Item | Why | Files | Verification |
|---|---|---|---|
| Get CI running (runner quota or local wrapper) | No build/test evidence exists | repo settings | Android CI green |
| Run iOS workflow | iOS compile has never been verified | `.github/workflows/ios-ci.yml` | green macOS run |
| Real-device order test | Turnstile WebView, checkout, Telegram alert untested | app + deployed function | order appears in `orders`, Telegram message arrives |
| Replace placeholder WhatsApp number | Customers would message a fake number | `001_initial_schema.sql` seed or dashboard | open Orders → WhatsApp button |
| Disable public sign-ups in Supabase Auth | Staff RLS assumes no self-registration | Supabase dashboard | sign-up rejected |
| Verify `place_order` privileges on live DB | README query must return `false, false` | SQL Editor | query output |

## P2 — Quality, performance, accessibility

| Item | Why | Files | Risk |
|---|---|---|---|
| `allowBackup="false"` or extraction rules | Saved order tokens go to cloud backup | `AndroidManifest.xml` | Low; changes backup behavior |
| Darken gold price text (#8A6A2F) | Contrast below WCAG AA | `Theme.kt`, `App.kt` | Low |
| Quantity stepper in product detail | One tap = one item today | `App.kt`, `ShopViewModel` | Low |
| Inline checkout field errors | Errors only show as snackbar | `App.kt` | Low |
| Parallel `refreshSavedOrders` | Sequential RPCs | `ShopViewModel` | Low |
| Unit tests for checkout validation | Untested logic | `ShopViewModelTest.kt` | None |
| Short-lived catalog cache | Startup wait on every launch | `LocalStore`, `ShopViewModel` | Medium; needs invalidation rule |
| Narrow R8 keep rules | Smaller APK | `proguard-rules.pro` | Medium; verify with release testing |

## P3 — Polish and operations

- App icon and splash (design asset needed).
- Split `App.kt` into one file per screen.
- Favourites card parity with home card; remove button.
- Keep tab/product across rotation (lifecycle ViewModel or `rememberSaveable`).
- Admin workflow: either keep Supabase dashboard with documented runbook, or build a small staff web panel protected by the same RLS.
- Crash reporting and basic analytics (privacy-respecting) to see real errors.
- Move rate limiting to a shared store if abuse appears.

## P4 — Long-term

- English localization (requires string resources).
- Public marketing website with catalog SEO (the app itself has no SEO surface).
- Online payment (ZainCash / QiCard enum values already exist in `payment_method`, but no integration). Requires a business decision and PCI-safe hosted flow; never store card data.
- Multi-branch expansion: schema already supports branches; the client picks one branch by `BRANCH_SLUG`.
- iOS App Store release.

## Explicitly out of scope for this pass

No payment integration, no admin UI, no web frontend, no new dependencies, no database changes to a live project, no deployment, no credential changes.
