# HTML & CSS Rendering Analysis

- **HTML (`web/index.html`, 90,137 B):**
  - No render-blocking external `<script>` in `<head>` (Tailwind CDN removed).
  - Inline `<script>` remains in `<body>` after all DOM markup, preserving `DEFAULT_CONFIG` textual replacement required by `tests/web` and production key injection. Extracting it to an external file is not recommended without changing the `DEFAULT_CONFIG` contract.
- **CSS Cascade Order:**
  - Verified in live DevTools that `cdn.tailwindcss.com` previously injected its `<style>` at the end of `<head>` *after* `mobile.css`.
  - Static build `web/assets/tailwind.345d98f3.css` (21,091 B) is linked after `mobile.css`, preserving the exact cascade order with zero visual regression.
  - No duplicate Tailwind CSS; `prefers-reduced-motion` is respected in `mobile.css`.
