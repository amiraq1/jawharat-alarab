# Mobile Performance

- **Viewports Tested in Playwright:** `320x568`, `360x740`, `390x844`, `1280x800` (with RTL `dir="rtl"` and 24px large root font-size on 320px).
- **Results:**
  - Zero horizontal overflow (`scrollWidth <= innerWidth + 1`) across all viewports.
  - `hero-640.webp` selected on mobile viewports (`<= 390px`).
  - `CLS <= 0.1` verified via `PerformanceObserver` across all viewports.
  - Under Slow-4G + 4x CPU throttling: Production LCP 6,212 ms / Long Tasks 5,889 ms -> PR #10 Preview LCP **3,548 ms** / Long Tasks **926 ms** (-84%), and Warm FCP **716 ms**.
