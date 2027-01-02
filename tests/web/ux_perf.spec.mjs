import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import assert from "node:assert/strict";
import { chromium } from "playwright";

const WEB_DIR = path.resolve("../../web");

function startStaticServer() {
  const server = http.createServer((req, res) => {
    const reqPath = (req.url || "/").split("?")[0];
    const rel = reqPath === "/" ? "index.html" : reqPath.replace(/^\/+/, "");
    const fullPath = path.join(WEB_DIR, rel);
    if (!fullPath.startsWith(WEB_DIR) || !fs.existsSync(fullPath)) {
      res.writeHead(404);
      res.end("Not found");
      return;
    }
    if (rel === "index.html") {
      let html = fs.readFileSync(fullPath, "utf8");
      html = html
        .replace('SUPABASE_URL: "https://gzabhpiglfabergznjoj.supabase.co"', 'SUPABASE_URL: "https://mock.supabase.co"')
        .replace('SUPABASE_ANON_KEY: ""', 'SUPABASE_ANON_KEY: "mock-anon-key-1234567890"');
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
      res.end(html);
      return;
    }
    const ext = path.extname(fullPath);
    const mimes = {
      ".css": "text/css; charset=utf-8",
      ".webp": "image/webp",
      ".woff2": "font/woff2",
      ".webmanifest": "application/manifest+json"
    };
    const mime = mimes[ext] || "application/octet-stream";
    res.writeHead(200, { "Content-Type": mime });
    fs.createReadStream(fullPath).pipe(res);
  });
  return new Promise((resolve) => {
    server.listen(0, "127.0.0.1", () => resolve({ server, url: `http://127.0.0.1:${server.address().port}` }));
  });
}

const BRANCH_ID = "00000000-0000-0000-0000-000000000001";
const CAT_ID = "00000000-0000-0000-0000-000000000002";
const PROD_ID = "00000000-0000-0000-0000-000000000003";
const VAR_ID = "00000000-0000-0000-0000-000000000004";
const AREA_ID = "00000000-0000-0000-0000-000000000005";

const { server, url } = await startStaticServer();
const browser = await chromium.launch();

try {
  // 1. Narrow mobile viewport (320x568), RTL, and large text (24px root font-size)
  {
    const context = await browser.newContext({ viewport: { width: 320, height: 568 } });
    const page = await context.newPage();
    let restRequests = 0;

    await page.route("https://mock.supabase.co/rest/v1/**", (route) => {
      restRequests++;
      const u = route.request().url();
      if (u.includes("/branches")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: BRANCH_ID, slug: "hay-al-wafaa", name_ar: "فرع حي الوفاء", address_ar: "النجف", whatsapp_phone: "9647800000000" }]) });
      if (u.includes("/categories")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: CAT_ID, slug: "men", name_ar: "رجالي" }]) });
      if (u.includes("/products")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: PROD_ID, category_id: CAT_ID, name_ar: "جاكيت بليزر كاجوال", description_ar: "وصف", base_price_iqd: 65000, compare_at_price_iqd: null, badge_ar: null, main_image_url: "", is_featured: true, product_variants: [{ id: VAR_ID, branch_id: BRANCH_ID, color_name_ar: "كحلي", color_hex: "#1E293B", size_label: "L", price_override_iqd: null, stock_qty: 3, image_url: null, is_active: true }] }]) });
      if (u.includes("/delivery_areas")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: AREA_ID, name_ar: "حي الوفاء", fee_iqd: 2000 }]) });
      return route.fulfill({ status: 404, body: "[]" });
    });

    const t0 = Date.now();
    await page.goto(url, { waitUntil: "domcontentloaded" });
    await page.waitForSelector(`[data-open-product="${PROD_ID}"]`);
    const catalogLoadMs = Date.now() - t0;

    // Enlarge root font size (accessibility large text)
    await page.evaluate(() => { document.documentElement.style.fontSize = "24px"; });
    await page.waitForTimeout(100);

    const layoutCheck = await page.evaluate(() => ({
      dir: document.documentElement.dir,
      scrollWidth: document.documentElement.scrollWidth,
      innerWidth: window.innerWidth,
    }));
    assert.equal(layoutCheck.dir, "rtl");
    assert.ok(layoutCheck.scrollWidth <= layoutCheck.innerWidth + 1, `Horizontal overflow on 320px large-text RTL: scrollWidth=${layoutCheck.scrollWidth} > innerWidth=${layoutCheck.innerWidth}`);

    // Empty search state
    await page.fill("#searchInputMobile", "كلمة_غير_موجودة");
    await page.waitForSelector("#emptyState:not(.hidden)");
    await page.fill("#searchInputMobile", "");

    // Checkout total visibility on narrow screen + large text
    await page.click(`[data-open-product="${PROD_ID}"]`);
    await page.click("#modalAddToCartBtn");
    await page.click("#openCartBtn");
    await page.click("#goToCheckoutBtn");
    const totalVisible = await page.locator("#checkoutTotal").isVisible();
    assert.ok(totalVisible, "#checkoutTotal must remain visible on 320px large-text screen");

    await context.close();
    console.log(`PASS: RTL 320px large-text & states (mocked catalogLoadMs=${catalogLoadMs}, restRequests=${restRequests})`);
  }

  // 2. Offline / connection failure state (fail-closed outage banner)
  {
    const context = await browser.newContext({ viewport: { width: 320, height: 568 } });
    const page = await context.newPage();
    await page.route("https://mock.supabase.co/rest/v1/**", (route) => route.abort("failed"));
    await page.goto(url, { waitUntil: "domcontentloaded" });
    await page.waitForSelector("#outageBanner:not(.hidden)");
    const emptyText = await page.locator("#emptyState").textContent();
    assert.ok(emptyText && emptyText.includes("تعذّر تحميل المنتجات"), `Expected failure state message, got: ${emptyText}`);
    await context.close();
    console.log("PASS: Offline/connection failure fail-closed outage banner");
  }

  // 3. Asset loading, fonts, hero srcset, CLS/LCP observers, interaction & multi-viewport RTL checks
  {
    const viewports = [
      { name: "mobile-320", width: 320, height: 568 },
      { name: "mobile-360", width: 360, height: 740 },
      { name: "mobile-390", width: 390, height: 844 },
      { name: "desktop-1280", width: 1280, height: 800 }
    ];
    for (const vp of viewports) {
      const context = await browser.newContext({ viewport: { width: vp.width, height: vp.height } });
      const page = await context.newPage();
      const failedLocalRequests = [];
      page.on("requestfailed", (req) => {
        if (req.url().startsWith(url)) failedLocalRequests.push(req.url());
      });
      await page.route("https://mock.supabase.co/rest/v1/**", (route) => {
        const u = route.request().url();
        if (u.includes("/branches")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: BRANCH_ID, slug: "hay-al-wafaa", name_ar: "فرع حي الوفاء", address_ar: "النجف", whatsapp_phone: "9647800000000" }]) });
        if (u.includes("/categories")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: CAT_ID, slug: "men", name_ar: "رجالي" }]) });
        if (u.includes("/products")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([
          { id: PROD_ID, category_id: CAT_ID, name_ar: "جاكيت بليزر كاجوال", description_ar: "وصف", base_price_iqd: 65000, compare_at_price_iqd: null, badge_ar: null, main_image_url: "", is_featured: true, product_variants: [{ id: VAR_ID, branch_id: BRANCH_ID, color_name_ar: "كحلي", color_hex: "#1E293B", size_label: "L", price_override_iqd: null, stock_qty: 3, image_url: null, is_active: true }] },
          { id: "00000000-0000-0000-0000-000000000013", category_id: CAT_ID, name_ar: "قميص قطن كلاسيك", description_ar: "وصف", base_price_iqd: 35000, compare_at_price_iqd: null, badge_ar: null, main_image_url: "", is_featured: false, product_variants: [{ id: "00000000-0000-0000-0000-000000000014", branch_id: BRANCH_ID, color_name_ar: "أبيض", color_hex: "#FFFFFF", size_label: "M", price_override_iqd: null, stock_qty: 4, image_url: null, is_active: true }] },
          { id: "00000000-0000-0000-0000-000000000023", category_id: CAT_ID, name_ar: "بنطال قماش رسمي", description_ar: "وصف", base_price_iqd: 45000, compare_at_price_iqd: null, badge_ar: null, main_image_url: "", is_featured: false, product_variants: [{ id: "00000000-0000-0000-0000-000000000024", branch_id: BRANCH_ID, color_name_ar: "أسود", color_hex: "#111827", size_label: "L", price_override_iqd: null, stock_qty: 2, image_url: null, is_active: true }] }
        ]) });
        if (u.includes("/delivery_areas")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: AREA_ID, name_ar: "حي الوفاء", fee_iqd: 2000 }]) });
        return route.fulfill({ status: 404, body: "[]" });
      });

      await page.addInitScript(() => {
        window.__cls = 0;
        window.__clsSources = [];
        window.__lcp = 0;
        try {
          new PerformanceObserver((list) => {
            for (const e of list.getEntries()) {
              if (!e.hadRecentInput) {
                window.__cls += e.value;
                window.__clsSources.push({
                  value: +e.value.toFixed(4),
                  nodes: (e.sources || []).map((s) => s.node ? (s.node.id || s.node.tagName) : "unknown")
                });
              }
            }
          }).observe({ type: "layout-shift", buffered: true });
          new PerformanceObserver((list) => {
            const entries = list.getEntries();
            if (entries.length) window.__lcp = entries[entries.length - 1].startTime;
          }).observe({ type: "largest-contentful-paint", buffered: true });
        } catch {}
      });

      await page.goto(url, { waitUntil: "networkidle" });
      await page.waitForSelector(`[data-open-product="${PROD_ID}"]`);
      const perf = await page.evaluate(async () => {
        await document.fonts.ready;
        const cairoLoaded = [...document.fonts].some((f) => f.family === "Cairo" && f.status === "loaded");
        const hero = document.querySelector("#heroSection img");
        const cssSheets = [...document.styleSheets].filter((s) => s.href && s.href.includes(".css"));
        return {
          cairoLoaded,
          heroLoaded: Boolean(hero && hero.complete && hero.naturalWidth > 0),
          heroCurrentSrc: hero ? hero.currentSrc : "",
          cssCount: cssSheets.length,
          scrollWidth: document.documentElement.scrollWidth,
          innerWidth: window.innerWidth,
          cls: window.__cls,
          clsSources: window.__clsSources,
          lcp: Math.round(window.__lcp)
        };
      });

      await assert.doesNotReject(async () => {
        assert.equal(failedLocalRequests.length, 0, `Failed local requests on ${vp.name}: ${failedLocalRequests.join(", ")}`);
        assert.ok(perf.cairoLoaded, `Cairo font did not load on ${vp.name}`);
        assert.ok(perf.heroLoaded, `Hero image failed to load on ${vp.name}`);
        assert.ok(perf.cssCount >= 2, `Expected at least 2 CSS stylesheets (mobile.css + tailwind), got ${perf.cssCount}`);
        assert.ok(perf.scrollWidth <= perf.innerWidth + 1, `Horizontal overflow on ${vp.name}: ${perf.scrollWidth} > ${perf.innerWidth}`);
        assert.ok(perf.cls <= 0.1, `CLS budget exceeded on ${vp.name}: ${perf.cls} sources=${JSON.stringify(perf.clsSources)}`);
      });

      if (vp.width <= 390) {
        assert.ok(perf.heroCurrentSrc.includes("hero-640.webp"), `Expected hero-640.webp on ${vp.name}, got ${perf.heroCurrentSrc}`);
      }

      // Test in-place favorite toggle does not recreate product article node, and debounced search filters cleanly
      if (vp.width === 390) {
        await page.evaluate(() => {
          window.__firstArticleRef = document.querySelector("#productGrid article");
        });
        await page.click(`[data-toggle-fav="${PROD_ID}"]`);
        const sameNode = await page.evaluate(() => window.__firstArticleRef === document.querySelector("#productGrid article"));
        assert.ok(sameNode, "Favorite toggle should update heart button in-place without rebuilding #productGrid");

        await page.fill("#searchInputMobile", "غير_موجود");
        await page.waitForSelector("#emptyState:not(.hidden)", { timeout: 2000 });
        await page.fill("#searchInputMobile", "");
        await page.waitForSelector(`[data-open-product="${PROD_ID}"]`, { timeout: 2000 });
      }
      await context.close();
    }
    console.log("PASS: Multi-viewport (320/360/390/1280) assets, Cairo font, hero srcset, CLS<=0.1 & in-place fav/search");
  }
} finally {
  await browser.close();
  server.close();
}
