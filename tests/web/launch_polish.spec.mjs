import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import assert from "node:assert/strict";
import { chromium } from "playwright";

const WEB_DIR = path.resolve("../../web");
const MIME = {
  ".html": "text/html; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".png": "image/png",
  ".webp": "image/webp",
  ".webmanifest": "application/manifest+json",
  ".txt": "text/plain; charset=utf-8",
  ".xml": "application/xml; charset=utf-8",
};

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
    const ext = path.extname(fullPath);
    if (rel === "index.html") {
      const html = fs.readFileSync(fullPath, "utf8")
        .replace('SUPABASE_URL: "https://gzabhpiglfabergznjoj.supabase.co"', 'SUPABASE_URL: "https://mock.supabase.co"')
        .replace('SUPABASE_ANON_KEY: ""', 'SUPABASE_ANON_KEY: "mock-anon-key-1234567890"');
      res.writeHead(200, { "Content-Type": MIME[ext] });
      res.end(html);
      return;
    }
    res.writeHead(200, { "Content-Type": MIME[ext] || "application/octet-stream" });
    fs.createReadStream(fullPath).pipe(res);
  });
  return new Promise((resolve) => {
    server.listen(0, "127.0.0.1", () => {
      resolve({ server, url: `http://127.0.0.1:${server.address().port}` });
    });
  });
}

const BRANCH_ID = "00000000-0000-0000-0000-000000000001";
const CAT_ID = "00000000-0000-0000-0000-000000000002";
const BLAZER_ID = "00000000-0000-0000-0000-000000000003";
const DRESS_ID = "00000000-0000-0000-0000-000000000006";

function product(id, name, imageUrl, variantId) {
  return {
    id,
    category_id: CAT_ID,
    name_ar: name,
    description_ar: "وصف",
    base_price_iqd: 65000,
    compare_at_price_iqd: null,
    badge_ar: null,
    main_image_url: imageUrl,
    is_featured: true,
    product_variants: [{
      id: variantId,
      branch_id: BRANCH_ID,
      color_name_ar: "كحلي",
      color_hex: "#1E293B",
      size_label: "L",
      price_override_iqd: null,
      stock_qty: 5,
      image_url: null,
      is_active: true,
    }],
  };
}

const { server, url } = await startStaticServer();
const browser = await chromium.launch();
try {
  const page = await browser.newPage({ viewport: { width: 390, height: 844 } });
  await page.route("https://invalid.example/**", (route) => route.abort());
  await page.route("https://mock.supabase.co/rest/v1/**", async (route) => {
    const u = route.request().url();
    const json = (body) => route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
    if (u.includes("/branches")) {
      return json([{ id: BRANCH_ID, slug: "hay-al-wafaa", name_ar: "فرع حي الوفاء", address_ar: "النجف", whatsapp_phone: "9647800000000" }]);
    }
    if (u.includes("/categories")) return json([{ id: CAT_ID, slug: "men", name_ar: "رجالي" }]);
    if (u.includes("/products")) {
      return json([
        product(BLAZER_ID, "جاكيت بليزر", "", "00000000-0000-0000-0000-000000000004"),
        product(DRESS_ID, "فستان بليسيه", "https://invalid.example/broken.webp", "00000000-0000-0000-0000-000000000007"),
      ]);
    }
    if (u.includes("/delivery_areas")) {
      return json([{ id: "00000000-0000-0000-0000-000000000005", name_ar: "حي الوفاء", fee_iqd: 2000 }]);
    }
    return route.fulfill({ status: 404, body: "[]" });
  });

  await page.goto(url, { waitUntil: "domcontentloaded" });
  await page.waitForSelector(`[data-open-product="${BLAZER_ID}"] img`);
  await page.waitForFunction((id) => {
    const img = document.querySelector(`[data-open-product="${id}"] img`);
    return img && img.src.endsWith("assets/p2.webp");
  }, DRESS_ID);

  const visibleText = await page.locator("body").innerText();
  assert.ok(!visibleText.includes("Supabase"), "Live UI must not mention Supabase");
  assert.ok(!visibleText.includes("تعديل الإعدادات"), "Live UI must not show settings text");
  assert.ok(!visibleText.includes("صورة المنتج"), "Gray product placeholder must not render");
  assert.equal(await page.locator("#modeBadgeText").evaluate((el) => el.classList.contains("hidden")), true);

  const blazerSrc = await page.locator(`[data-open-product="${BLAZER_ID}"] img`).first().getAttribute("src");
  assert.ok(blazerSrc.endsWith("assets/p1.webp"), `Empty blazer image must fall back to p1.webp, got ${blazerSrc}`);

  const whatsappLinks = page.locator(".branch-whatsapp-link");
  assert.equal(await whatsappLinks.count(), 2);
  for (let i = 0; i < 2; i += 1) {
    assert.equal(await whatsappLinks.nth(i).isVisible(), true);
    const href = await whatsappLinks.nth(i).getAttribute("href");
    assert.ok(href.startsWith("https://wa.me/9647800000000"), `Unexpected WhatsApp href: ${href}`);
  }

  const manifest = await page.evaluate(async () => {
    const res = await fetch("manifest.webmanifest");
    return res.json();
  });
  const iconSizes = (manifest.icons || []).map((icon) => icon.sizes);
  assert.ok(iconSizes.includes("192x192"), "Manifest must include a 192x192 icon");
  assert.ok(iconSizes.includes("512x512"), "Manifest must include a 512x512 icon");
  for (const icon of manifest.icons) {
    const status = await page.evaluate(async (src) => (await fetch(src)).status, icon.src);
    assert.equal(status, 200, `Manifest icon must load: ${icon.src}`);
  }

  const structuredData = await page.evaluate(() => {
    const el = document.querySelector('script[type="application/ld+json"]');
    return el ? JSON.parse(el.textContent) : null;
  });
  assert.equal(structuredData?.["@type"], "LocalBusiness");
  assert.equal(structuredData?.telephone, "+9647830960059");

  console.log("PASS: launch polish (clean live badge, image fallbacks, WhatsApp, PWA icons, LocalBusiness)");
} finally {
  await browser.close();
  server.close();
}
