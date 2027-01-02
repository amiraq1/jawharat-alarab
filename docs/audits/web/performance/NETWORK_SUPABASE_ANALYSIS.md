# Network & Supabase Analysis

- **Preconnect:** `<link rel="preconnect" href="https://gzabhpiglfabergznjoj.supabase.co" crossorigin />` added.
- **Catalog Waterfall:**
  - Previously: `branches` -> (`categories` + `products` + `delivery_areas`).
  - Now: (`branches` || `categories`) -> (`products` + `delivery_areas`).
  - Total initial REST requests: 4 (small JSON payloads: branches 198 B, categories 275 B, delivery_areas 484 B, products 3,081 B).
- **Catalog Caching & RPC:**
  - Fail-closed behavior is preserved: on outage, no `DEMO_DATA` fallback and no stale cached prices are used as authoritative.
  - A single `SECURITY INVOKER` RLS-respecting RPC (`get_storefront_catalog(p_branch_slug text)`) was drafted and proposed without executing any migration, awaiting owner approval.
