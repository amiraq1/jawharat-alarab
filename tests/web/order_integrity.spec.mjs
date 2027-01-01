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
      let html = fs.readFileSync(fullPath, "utf8");
      html = html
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
      const addr = server.address();
      resolve({ server, url: `http://127.0.0.1:${addr.port}` });
    });
  });
}

const BRANCH_ID = "00000000-0000-0000-0000-000000000001";
const CAT_ID = "00000000-0000-0000-0000-000000000002";
const PROD_ID = "00000000-0000-0000-0000-000000000003";
const VAR_ID = "00000000-0000-0000-0000-000000000004";
const AREA_ID = "00000000-0000-0000-0000-000000000005";

async function setupMockedPage(browser, baseUrl, placeOrderHandler) {
  const context = await browser.newContext();
  const page = await context.newPage();

  await page.route("https://mock.supabase.co/rest/v1/**", async (route) => {
    const u = route.request().url();
    if (u.includes("/branches")) {
      return route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify([{
          id: BRANCH_ID,
          slug: "hay-al-wafaa",
          name_ar: "فرع حي الوفاء",
          address_ar: "النجف",
          whatsapp_phone: "9647800000000",
        }]),
      });
    }
    if (u.includes("/categories")) {
      return route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify([{ id: CAT_ID, slug: "men", name_ar: "رجالي" }]),
      });
    }
    if (u.includes("/products")) {
      return route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify([{
          id: PROD_ID,
          category_id: CAT_ID,
          name_ar: "جاكيت بليزر",
          description_ar: "وصف",
          base_price_iqd: 65000,
          compare_at_price_iqd: null,
          badge_ar: null,
          main_image_url: "",
          is_featured: true,
          product_variants: [{
            id: VAR_ID,
            branch_id: BRANCH_ID,
            color_name_ar: "كحلي",
            color_hex: "#1E293B",
            size_label: "L",
            price_override_iqd: null,
            stock_qty: 5,
            image_url: null,
            is_active: true,
          }],
        }]),
      });
    }
    if (u.includes("/delivery_areas")) {
      return route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify([{ id: AREA_ID, name_ar: "حي الوفاء", fee_iqd: 2000 }]),
      });
    }
    return route.fulfill({ status: 404, body: "[]" });
  });

  await page.route("https://mock.supabase.co/functions/v1/place-order", placeOrderHandler);
  await page.goto(baseUrl, { waitUntil: "domcontentloaded" });
  await page.waitForSelector(`[data-open-product="${PROD_ID}"]`);
  return { context, page };
}

async function addProductAndOpenCheckout(page) {
  await page.click(`[data-open-product="${PROD_ID}"]`);
  await page.click("#modalAddToCartBtn");
  await page.click("#openCartBtn");
  await page.click("#goToCheckoutBtn");
  await page.fill("#custNameInput", "أحمد علي");
  await page.fill("#custPhoneInput", "07801234567");
  await page.fill("#addressInput", "قرب جامع حي الوفاء");
}

const { server, url } = await startStaticServer();
const browser = await chromium.launch();

try {
  // Test 1: After an attempted submit, request_id must stay intact across cart edits and reloads
  {
    const reqIds = [];
    const { context, page } = await setupMockedPage(browser, url, async (route) => {
      const body = JSON.parse(route.request().postData() || "{}");
      reqIds.push(body.request_id);
      if (reqIds.length === 1) {
        return route.abort("timedout");
      }
      return route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({
          order_id: "00000000-0000-0000-0000-000000000099",
          request_id: body.request_id,
          order_code: "JA-1001",
          tracking_token: "00000000-0000-0000-0000-000000000088",
          status: "pending",
          subtotal_iqd: 65000,
          delivery_fee_iqd: 2000,
          total_iqd: 67000,
          branch_whatsapp: "9647800000000",
        }),
      });
    });

    await addProductAndOpenCheckout(page);
    await page.click("#submitOrderBtn");
    await page.waitForTimeout(300);
    assert.equal(reqIds.length, 1, "First submit must send 1 request");

    // Close checkout, edit cart qty, reload page, and resubmit
    await page.click("#closeCheckoutBtn");
    await page.click("#openCartBtn");
    await page.click(`[data-cart-inc="${VAR_ID}"]`);
    await page.reload({ waitUntil: "domcontentloaded" });
    await page.waitForSelector("#openCartBtn");
    await page.click("#openCartBtn");
    await page.click("#goToCheckoutBtn");
    await page.fill("#custNameInput", "أحمد علي");
    await page.fill("#custPhoneInput", "07801234567");
    await page.fill("#addressInput", "قرب جامع حي الوفاء");
    await page.click("#submitOrderBtn");
    await page.waitForTimeout(300);

    assert.equal(reqIds.length, 2, "Second submit must send 2nd request");
    assert.equal(reqIds[1], reqIds[0], "request_id MUST remain the same after attempted submit across cart edit & reload");
    await context.close();
    console.log("PASS: Test 1 (request_id preserved across cart edit & reload after attempted submit)");
  }

  // Test 2: REQUEST_ID_CONFLICT must show existing order code and require explicit choice before rotating request_id
  {
    const reqIds = [];
    const { context, page } = await setupMockedPage(browser, url, async (route) => {
      const body = JSON.parse(route.request().postData() || "{}");
      reqIds.push(body.request_id);
      if (reqIds.length === 1) {
        return route.fulfill({
          status: 409,
          contentType: "application/json",
          body: JSON.stringify({ error: "REQUEST_ID_CONFLICT", existing_order_code: "JA-1042" }),
        });
      }
      return route.fulfill({
        status: 200,
        contentType: "application/json",
        body: JSON.stringify({
          order_id: "00000000-0000-0000-0000-000000000100",
          request_id: body.request_id,
          order_code: "JA-1043",
          tracking_token: "00000000-0000-0000-0000-000000000089",
          status: "pending",
          subtotal_iqd: 65000,
          delivery_fee_iqd: 2000,
          total_iqd: 67000,
          branch_whatsapp: "9647800000000",
        }),
      });
    });

    await addProductAndOpenCheckout(page);
    await page.click("#submitOrderBtn");

    // Must show conflict banner with existing order code and explicit choice button
    const conflictBox = await page.waitForSelector("#requestConflictBox:not(.hidden)", { timeout: 3000 });
    const conflictText = await conflictBox.textContent();
    assert.ok(conflictText && conflictText.includes("JA-1042"), `Expected JA-1042 in conflict box, got: ${conflictText}`);

    // Explicit choice to place a new order rotates request_id
    await page.click("#confirmNewOrderAfterConflictBtn");
    await page.click("#submitOrderBtn");
    await page.waitForTimeout(300);

    assert.equal(reqIds.length, 2, "Expected 2 submit requests");
    assert.notEqual(reqIds[1], reqIds[0], "request_id must rotate only after explicit user choice");
    await context.close();
    console.log("PASS: Test 2 (REQUEST_ID_CONFLICT shows existing order code and requires explicit choice)");
  }

  // Test 3: Settings panel is removed and any saved ja_web_config is ignored
  {
    const evilHits = [];
    const context = await browser.newContext();
    await context.addInitScript(() => {
      localStorage.setItem(
        "ja_web_config",
        JSON.stringify({
          SUPABASE_URL: "https://evil.example",
          SUPABASE_ANON_KEY: "evil-key-1234567890",
          TURNSTILE_SITE_KEY: "",
        })
      );
    });
    const page = await context.newPage();
    await page.route("https://evil.example/**", (route) => {
      evilHits.push(route.request().url());
      return route.abort();
    });
    await page.route("https://mock.supabase.co/rest/v1/**", (route) => {
      const u = route.request().url();
      if (u.includes("/branches")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([{ id: BRANCH_ID, slug: "hay-al-wafaa", name_ar: "فرع حي الوفاء", address_ar: "النجف", whatsapp_phone: "9647800000000" }]) });
      if (u.includes("/categories")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([]) });
      if (u.includes("/products")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([]) });
      if (u.includes("/delivery_areas")) return route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify([]) });
      return route.fulfill({ status: 404, body: "[]" });
    });
    await page.goto(url, { waitUntil: "domcontentloaded" });
    await page.waitForTimeout(300);

    assert.equal(evilHits.length, 0, "Saved ja_web_config must be ignored");
    assert.equal(await page.locator("#configModal").count(), 0, "#configModal must not exist in production");
    assert.equal(await page.locator("#openConfigBtn").count(), 0, "#openConfigBtn must not exist in production");
    await context.close();
    console.log("PASS: Test 3 (settings panel removed and ja_web_config ignored)");
  }
} finally {
  await browser.close();
  server.close();
}
