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
    const mime = ext === ".css" ? "text/css; charset=utf-8" : "application/octet-stream";
    res.writeHead(200, { "Content-Type": mime });
    fs.createReadStream(fullPath).pipe(res);
  });
  return new Promise((resolve) => {
    server.listen(0, "127.0.0.1", () => resolve({ server, url: `http://127.0.0.1:${server.address().port}` }));
  });
}

const BRANCH_ID = "00000000-0000-0000-0000-000000000001";
const CAT_ID = "00000000-0000-0000-0000-000000000002";

const TEST_PRODUCTS = [
  {
    id: "p-oos",
    category_id: CAT_ID,
    name_ar: "منتج نافد رخيص",
    description_ar: "",
    base_price_iqd: 10000,
    compare_at_price_iqd: null,
    badge_ar: null,
    main_image_url: "",
    is_featured: false,
    product_variants: [
      { id: "v-oos", branch_id: BRANCH_ID, color_name_ar: "أسود", color_hex: "#000000", size_label: "M", price_override_iqd: 10000, stock_qty: 0, image_url: null, is_active: true },
    ],
  },
  {
    id: "p-low-override",
    category_id: CAT_ID,
    name_ar: "منتج بسعر بديل أقل",
    description_ar: "",
    base_price_iqd: 50000,
    compare_at_price_iqd: null,
    badge_ar: null,
    main_image_url: "",
    is_featured: false,
    product_variants: [
      { id: "v-lo-1", branch_id: BRANCH_ID, color_name_ar: "أزرق", color_hex: "#1E293B", size_label: "S", price_override_iqd: 42000, stock_qty: 2, image_url: null, is_active: true },
      { id: "v-lo-2", branch_id: BRANCH_ID, color_name_ar: "أزرق", color_hex: "#1E293B", size_label: "M", price_override_iqd: null, stock_qty: 2, image_url: null, is_active: true },
    ],
  },
  {
    id: "p-oos-cheap-var",
    category_id: CAT_ID,
    name_ar: "منتج متغير نافد أرخص",
    description_ar: "",
    base_price_iqd: 50000,
    compare_at_price_iqd: null,
    badge_ar: null,
    main_image_url: "",
    is_featured: false,
    product_variants: [
      { id: "v-oc-1", branch_id: BRANCH_ID, color_name_ar: "رمادي", color_hex: "#666666", size_label: "S", price_override_iqd: 30000, stock_qty: 0, image_url: null, is_active: true },
      { id: "v-oc-2", branch_id: BRANCH_ID, color_name_ar: "رمادي", color_hex: "#666666", size_label: "L", price_override_iqd: 55000, stock_qty: 3, image_url: null, is_active: true },
    ],
  },
  {
    id: "p-high-override",
    category_id: CAT_ID,
    name_ar: "منتج بسعر بديل أعلى",
    description_ar: "",
    base_price_iqd: 50000,
    compare_at_price_iqd: null,
    badge_ar: null,
    main_image_url: "",
    is_featured: false,
    product_variants: [
      { id: "v-hi-1", branch_id: BRANCH_ID, color_name_ar: "بني", color_hex: "#553311", size_label: "M", price_override_iqd: 60000, stock_qty: 2, image_url: null, is_active: true },
      { id: "v-hi-2", branch_id: BRANCH_ID, color_name_ar: "بني", color_hex: "#553311", size_label: "L", price_override_iqd: 70000, stock_qty: 1, image_url: null, is_active: true },
    ],
  },
  {
    id: "p-base-only",
    category_id: CAT_ID,
    name_ar: "منتج دون سعر بديل",
    description_ar: "",
    base_price_iqd: 48000,
    compare_at_price_iqd: null,
    badge_ar: null,
    main_image_url: "",
    is_featured: false,
    product_variants: [
      { id: "v-bo-1", branch_id: BRANCH_ID, color_name_ar: "أخضر", color_hex: "#225522", size_label: "M", price_override_iqd: null, stock_qty: 4, image_url: null, is_active: true },
    ],
  },
];

const { server, url } = await startStaticServer();
const browser = await chromium.launch();

try {
  const context = await browser.newContext();
  const page = await context.newPage();
  await page.route("https://mock.supabase.co/rest/v1/**", (route) => {
    const u = route.request().url();
    if (u.includes("/branches")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: BRANCH_ID, slug: "hay-al-wafaa", name_ar: "فرع حي الوفاء", address_ar: "النجف", whatsapp_phone: "9647800000000" }]) });
    if (u.includes("/categories")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: CAT_ID, slug: "men", name_ar: "رجالي" }]) });
    if (u.includes("/products")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(TEST_PRODUCTS) });
    if (u.includes("/delivery_areas")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([]) });
    return route.fulfill({ status: 404, body: "[]" });
  });

  await page.goto(url, { waitUntil: "domcontentloaded" });
  await page.waitForSelector('[data-open-product="p-low-override"]');

  // Verify card pricing text
  const cardLow = await page.locator("article", { hasText: "منتج بسعر بديل أقل" }).textContent();
  assert.ok(cardLow.includes("ابتداءً من 42,000 د.ع"), `Expected range starting at 42,000, got: ${cardLow}`);

  const cardOosCheapVar = await page.locator("article", { hasText: "منتج متغير نافد أرخص" }).textContent();
  assert.ok(cardOosCheapVar.includes("55,000 د.ع") && !cardOosCheapVar.includes("30,000"), `OOS cheaper variant must not lower price: ${cardOosCheapVar}`);

  const cardBaseOnly = await page.locator("article", { hasText: "منتج دون سعر بديل" }).textContent();
  assert.ok(cardBaseOnly.includes("48,000 د.ع") && !cardBaseOnly.includes("ابتداءً من"), `Single base price must not show range: ${cardBaseOnly}`);

  const cardOos = await page.locator("article", { hasText: "منتج نافد رخيص" }).textContent();
  assert.ok(cardOos.includes("نفذت الكمية حالياً"), `OOS product must show out of stock status: ${cardOos}`);

  // Verify price-asc sort places OOS last and sorts by card price (42k, 48k, 55k, 60k, OOS)
  await page.selectOption("#sortSelect", "price-asc");
  const ascTitles = await page.locator("#productGrid article h3").allTextContents();
  assert.deepEqual(ascTitles, [
    "منتج بسعر بديل أقل",
    "منتج دون سعر بديل",
    "منتج متغير نافد أرخص",
    "منتج بسعر بديل أعلى",
    "منتج نافد رخيص",
  ]);

  // Verify price-desc sort still places OOS last (60k, 55k, 48k, 42k, OOS)
  await page.selectOption("#sortSelect", "price-desc");
  const descTitles = await page.locator("#productGrid article h3").allTextContents();
  assert.deepEqual(descTitles, [
    "منتج بسعر بديل أعلى",
    "منتج متغير نافد أرخص",
    "منتج دون سعر بديل",
    "منتج بسعر بديل أقل",
    "منتج نافد رخيص",
  ]);

  await context.close();
  console.log("PASS: Web variant pricing & sorting (all 5 cases + asc/desc)");
} finally {
  await browser.close();
  server.close();
}
