# JavaScript Runtime Optimization

Audited storefront functions in `web/index.html`:
- `loadCatalog()` & `supaFetch()`: Added `AbortController` propagation in `supaFetch` and cancellation of superseded in-flight `loadCatalog()` calls on retry/reload to prevent concurrent response races.
- `renderProducts()` & favorite toggle (`data-toggle-fav`): Previously rebuilt the entire `#productGrid.innerHTML` on every heart click. Updated to mutate only the clicked button's `aria-label`, `aria-pressed`, and icon in-place.
- Search input (`searchInputDesktop` / `searchInputMobile`): Added `150ms` debounce on `renderProducts()` while keeping input mirroring synchronous.
- `renderAll()`: Skips `renderCartDrawer()` when `#cartDrawer` is hidden during initial load (`#openCartBtn` already renders it on open).
- `syncCartWithCatalog()`, `handleOrderSubmit()`, `refreshLiveOrderStatuses()`: Preserved intact with zero behavioral or security changes.
