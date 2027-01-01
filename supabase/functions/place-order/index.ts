// Supabase Edge Function: place-order (v1.6 — Fail-Closed & Hardened)
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const JSON_HEADERS = { "Content-Type": "application/json; charset=utf-8" };
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const RATE_WINDOW_MS = 60_000;
const MAX_REQUESTS_PER_WINDOW = 5;
const MAX_TRACKED_IPS = 1000;
const ipHits = new Map<string, number[]>();

function corsHeadersFor(origin: string | null): Record<string, string> {
  const configured = (Deno.env.get("CORS_ALLOWED_ORIGIN") ?? "")
    .split(",")
    .map((value) => { const v = value.trim(); return v.endsWith("/") ? v.slice(0, -1) : v; })
    .filter(Boolean);
  const base: Record<string, string> = {
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
    "Access-Control-Max-Age": "86400",
    Vary: "Origin",
  };
  if (configured.length === 0) {
    return { ...base, "Access-Control-Allow-Origin": "*" };
  }
  if (origin && configured.includes(origin.endsWith("/") ? origin.slice(0, -1) : origin)) {
    return { ...base, "Access-Control-Allow-Origin": origin };
  }
  return base;
}

function isRateLimited(key: string): boolean {
  const now = Date.now();
  if (ipHits.size > MAX_TRACKED_IPS) {
    for (const [k, times] of ipHits.entries()) {
      const alive = times.filter((t) => now - t < RATE_WINDOW_MS);
      if (alive.length === 0) ipHits.delete(k);
      else ipHits.set(k, alive);
    }
  }
  const recent = (ipHits.get(key) ?? []).filter((t) => now - t < RATE_WINDOW_MS);
  if (recent.length >= MAX_REQUESTS_PER_WINDOW) {
    ipHits.set(key, recent);
    return true;
  }
  recent.push(now);
  ipHits.set(key, recent);
  return false;
}

async function verifyCaptcha(
  token: string,
  ip: string,
): Promise<{ ok: boolean; status: number; code: string }> {
  const mode = (Deno.env.get("CAPTCHA_MODE") ?? "turnstile").toLowerCase();
  if (mode === "disabled_dev_only") {
    console.warn("WARNING: CAPTCHA_MODE=disabled_dev_only — do NOT use in production!");
    return { ok: true, status: 200, code: "OK" };
  }

  const secret = Deno.env.get("TURNSTILE_SECRET_KEY");
  if (!secret) {
    console.error("TURNSTILE_SECRET_KEY is not configured while CAPTCHA_MODE=turnstile.");
    return { ok: false, status: 503, code: "CAPTCHA_MISCONFIGURED" };
  }
  const expectedHost = Deno.env.get("TURNSTILE_ALLOWED_HOSTNAME");
  if (!expectedHost) {
    // Fail closed: never accept tokens for an unchecked hostname in production mode.
    console.error("TURNSTILE_ALLOWED_HOSTNAME is not configured while CAPTCHA_MODE=turnstile.");
    return { ok: false, status: 503, code: "CAPTCHA_MISCONFIGURED" };
  }
  if (!token) {
    return { ok: false, status: 403, code: "CAPTCHA_REQUIRED" };
  }

  const form = new FormData();
  form.append("secret", secret);
  form.append("response", token);
  form.append("remoteip", ip);

  try {
    const res = await fetch("https://challenges.cloudflare.com/turnstile/v0/siteverify", {
      method: "POST",
      body: form,
    });
    const data = await res.json();
    if (!data.success) {
      return { ok: false, status: 403, code: "CAPTCHA_FAILED" };
    }
    if (data.hostname !== expectedHost) {
      return { ok: false, status: 403, code: "CAPTCHA_FAILED" };
    }
    return { ok: true, status: 200, code: "OK" };
  } catch (err) {
    console.error("Turnstile verification request failed:", err);
    return { ok: false, status: 503, code: "CAPTCHA_MISCONFIGURED" };
  }
}

function mapSqlError(raw: string): string {
  if (raw.startsWith("INSUFFICIENT_STOCK")) return "OUT_OF_STOCK";
  if (raw.includes("INVALID_IRAQI_PHONE")) return "INVALID_PHONE";
  if (raw.includes("INVALID_CUSTOMER_NAME")) return "INVALID_CUSTOMER_NAME";
  if (raw.includes("CART_EMPTY")) return "CART_EMPTY";
  if (raw.includes("BRANCH_NOT_FOUND")) return "BRANCH_NOT_FOUND";
  if (raw.includes("REQUEST_ID_REQUIRED")) return "REQUEST_ID_REQUIRED";
  if (raw.includes("INVALID_ITEM_PAYLOAD")) return "INVALID_ITEM_PAYLOAD";
  if (raw.includes("DELIVERY_ADDRESS_REQUIRED")) return "ADDRESS_REQUIRED";
  if (raw.includes("VARIANT_NOT_FOUND")) return "VARIANT_NOT_FOUND";
  if (raw.includes("DELIVERY_AREA_NOT_FOUND")) return "INVALID_DELIVERY_AREA";
  if (raw.includes("MAX_QTY_PER_VARIANT_EXCEEDED") || raw.includes("MAX_ORDER_ITEMS_EXCEEDED")) return "MAX_QTY_EXCEEDED";
  return "ORDER_REJECTED";
}

async function sendTelegramAlert(text: string): Promise<boolean> {
  const botToken = Deno.env.get("TELEGRAM_BOT_TOKEN");
  const chatId = Deno.env.get("TELEGRAM_CHAT_ID");
  if (!botToken || !chatId) return false;

  try {
    const res = await fetch(`https://api.telegram.org/bot${botToken}/sendMessage`, {
      method: "POST",
      headers: JSON_HEADERS,
      body: JSON.stringify({
        chat_id: chatId,
        text,
        disable_web_page_preview: true,
      }),
      // Never let a slow Telegram call delay the customer's order response.
      signal: AbortSignal.timeout(5000),
    });
    return res.ok;
  } catch {
    return false;
  }
}

Deno.serve(async (req) => {
  const cors = corsHeadersFor(req.headers.get("origin"));
  const reply = (payload: unknown, status: number) =>
    new Response(JSON.stringify(payload), { status, headers: { ...JSON_HEADERS, ...cors } });

  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: cors });
  }

  if (req.method !== "POST") {
    return reply({ error: "METHOD_NOT_ALLOWED" }, 405);
  }

  const clientIp = req.headers.get("x-forwarded-for")?.split(",")[0]?.trim() ?? "unknown";
  if (isRateLimited(clientIp)) {
    return reply({ error: "RATE_LIMITED" }, 429);
  }

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return reply({ error: "INVALID_JSON" }, 400);
  }

  if (typeof body.request_id !== "string" || !UUID_RE.test(body.request_id)) {
    return reply({ error: "INVALID_REQUEST_ID" }, 400);
  }
  if (typeof body.customer_name !== "string" || typeof body.customer_phone !== "string") {
    return reply({ error: "INVALID_CUSTOMER_FIELDS" }, 400);
  }
  const fulfillment = body.fulfillment ?? "delivery";
  if (fulfillment !== "delivery" && fulfillment !== "pickup") {
    return reply({ error: "INVALID_FULFILLMENT" }, 400);
  }

  const items = body.items;
  if (!Array.isArray(items) || items.length === 0 || items.length > 50) {
    return reply({ error: "INVALID_ITEMS" }, 400);
  }
  for (const item of items) {
    const obj = item as Record<string, unknown>;
    const qty = Number(obj?.qty);
    if (!obj || typeof obj.variant_id !== "string" || !UUID_RE.test(obj.variant_id) || !Number.isInteger(qty) || qty < 1 || qty > 20) {
      return reply({ error: "INVALID_ITEM_ENTRY" }, 400);
    }
  }

  const captcha = await verifyCaptcha(String(body.turnstile_token ?? ""), clientIp);
  if (!captcha.ok) {
    return reply({ error: captcha.code }, captcha.status);
  }

  try {
    const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
    const supabase = createClient(supabaseUrl, serviceKey);

    const { data, error } = await supabase.rpc("place_order", {
      p_request_id: body.request_id,
      p_branch_slug: typeof body.branch_slug === "string" ? body.branch_slug : "hay-al-wafaa",
      p_customer_name: body.customer_name,
      p_customer_phone: body.customer_phone,
      p_fulfillment: fulfillment,
      p_delivery_area_id: typeof body.delivery_area_id === "string" ? body.delivery_area_id : null,
      p_address_note: typeof body.address_note === "string" ? body.address_note : "",
      p_items: items,
    });

    if (error) {
      console.error("place_order RPC failed:", error.message);
      const mapped = mapSqlError(error.message ?? "");
      // Known validation codes are client errors; anything else is a server fault.
      const status = mapped === "ORDER_REJECTED" ? 500 : 400;
      return reply({ error: mapped }, status);
    }

    if (data?.notification_text) {
      const sent = await sendTelegramAlert(String(data.notification_text));
      if (sent && data?.order_id) {
        await supabase
          .from("orders")
          .update({ notified_at: new Date().toISOString() })
          .eq("id", data.order_id);
      }
    }

    return reply(data, 200);
  } catch (err) {
    console.error("Unexpected place-order error:", err);
    return reply({ error: "INTERNAL_ERROR" }, 500);
  }
});
