# Performance Audit

Method: code review and static reasoning. **No runtime measurement was made** (no build, no device, no live backend). No speedup is claimed; items below describe changes and their expected effect, plus how to measure them.

## Existing optimizations (verified)

- Release build enables R8 minify and resource shrinking (`composeApp/build.gradle.kts`).
- Product lists use stable keys (`key = { it.id }`, `key = { it.variantId }`), so Compose reuses items.
- Home search/filter result is `remember`ed on `(products, selectedCategoryId, searchQuery)`.
- Only one Supabase client (lazy singleton); PostgREST selects only what screens need (`*, product_variants!inner(*)` for products).
- Images load through Coil 3 with Ktor; list thumbnails are fixed 76dp so decode size stays small.
- Database indexes exist for every hot path:
  - `products(category_id, is_active)`, `products.slug`, `product_variants(product_id, branch_id, is_active)`, `product_variants.sku`
  - `orders(branch_id, status, created_at DESC)`, `orders(order_code, tracking_token)`, `orders.request_id` unique
  - `order_items(order_id)`
- `place_order` locks only the requested variant rows in deterministic order and aggregates duplicate payload lines before validation.

## Change in this pass

| Item | Before | After | Expected effect | How to measure |
|---|---|---|---|---|
| Startup catalog load | 4 sequential requests (branch, categories, products, delivery areas) | Branch first, then categories/products/areas in parallel | Saves about 2 network round trips on cellular (~100–300 ms each) | Log timestamps around `loadInitialData` in debug build; compare against `93dff4e` |

The change is in `ShopViewModel.loadInitialData` (`async`/`await`). Behavior on failure is unchanged: any failed call lands in the same `onFailure` snackbar.

## Remaining opportunities (not implemented)

1. **Catalog caching:** products and delivery areas reload on every app start. A short-lived cache in `LocalStore` with a timestamp would remove the cold-start wait; needs an invalidation rule when staff edit the catalog.
2. **Image delivery:** unbounded `main_image_url` sizes. Staff should upload WebP near 800 px; the storage bucket already limits files to 2 MB and allows WebP/JPEG/PNG. Home thumbnails could request a transformed URL if Supabase image transformations are enabled.
3. **Catalog pagination:** not needed at 3–100 products; PostgREST query has no range limit today. Add `.limit()` when the catalog grows.
4. **R8 keep rules:** `-keep class io.ktor.**` and `io.github.jan.supabase.**` keep far more than needed. Narrow only with a release build and crash reports available to verify.
5. **Order status refresh:** one RPC per saved order, sequential. Parallelize for many orders.

## Targets for the next measured pass

| Metric | Target | Status |
|---|---|---|
| Cold start to catalog visible (demo build) | < 1.5 s on a mid-range Android device | Not measured |
| Cold start to catalog visible (production backend) | < 2.5 s on 4G | Not measured |
| Release APK size | < 15 MB | Not measured |
| `loadInitialData` network wall time | 1 RTT after branch instead of 3 | Changed in code; not measured |
