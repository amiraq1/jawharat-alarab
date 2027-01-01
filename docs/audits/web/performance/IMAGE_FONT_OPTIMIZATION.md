# Image & Font Optimization

- **Hero Image:**
  - Added `hero-640.webp` (29,352 B, 640x360) and `hero-960.webp` (45,996 B, 960x540) alongside `hero.webp` (63,380 B, 1200x675).
  - Verified on 390px mobile (both Playwright and Preview) that the browser selects `hero-640.webp` via `srcset`/`sizes`, saving 53.7% bytes over `hero.webp`.
  - `fetchpriority="high"`, `width="1200"`, `height="675"`, `decoding="async"`, no `loading="lazy"`.
- **Product Images:**
  - First 2 product cards omit `loading="lazy"`; remaining cards use `loading="lazy"` with `width="640" height="640"` and `aspect-ratio: 1 / 1` in `mobile.css`.
  - Live production currently has 3 products with empty `main_image_url` (0 Supabase Storage image downloads observed).
- **Fonts:**
  - Self-hosted `cairo-v31-arabic.woff2` (30,896 B) and `cairo-v31-latin.woff2` (33,820 B) with `font-display: swap` and `font-weight: 400 800`.
  - Only `cairo-v31-arabic.woff2` is preloaded.
  - `Inter` was verified `unloaded` in production DevTools and removed.
