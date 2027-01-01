// Supabase Edge Function: place-order (v2.3 — Fail-Closed, Strict CORS, Server Price Guard)
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const ALLOWED_ORIGIN = Deno.env.get("CORS_ALLOWED_ORIGIN") ?? "https://jawharat-alarab.amnabd.com";
const CORS_HEADERS = {
  "Access-Control-Allow-Origin": ALLOWED_ORIGIN,
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Vary": "Origin",
};
const JSON_HEADERS = {
  "Content-Type": "application/json; charset=utf-8",
  ...CORS_HEADERS,
};
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const RATE_WINDOW_MS = 60_000;
const MAX_REQUESTS_PER_WINDOW = 5;
const MAX_TRACKED_IPS = 1000;
const MAX_BODY_BYTES = 32_768;
const ipHits = new Map<string, number[]>();

export function extractClientIp(req: Request): string {
  const cfIp = req.headers.get("cf-connecting-ip")?.trim();
  if (cfIp) return cfIp;
  const realIp = req.headers.get("x-real-ip")?.trim();
  if (realIp) return realIp;
  const xff = req.headers.get("x-forwarded-for");
  if (xff) {
    const parts = xff.split(",").map((s) => s.trim()).filter(Boolean);
    if (parts.length > 0) return parts[parts.length - 1];
  }
  return "unknown";
}

function jsonResponse(payload: unknown, status: number): Response {
  return new Response(JSON.stringify(payload), { status, headers: JSON_HEADERS });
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
  const expectedHost = Deno.env.get("TURNSTILE_ALLOWED_HOSTNAME")?.trim();
  if (!secret || !expectedHost) {
    console.error("TURNSTILE_SECRET_KEY or TURNSTILE_ALLOWED_HOSTNAME is missing while CAPTCHA_MODE=turnstile.");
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
      signal: AbortSignal.timeout(8000),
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

function mapSqlError(raw: string): {
  code: string;
  status: number;
  actual_total_iqd?: number;
  existing_order_code?: string;
} {
  if (raw.startsWith("REQUEST_ID_CONFLICT")) {
    const existingOrderCode = raw.split(":")[1]?.trim();
    return {
      code: "REQUEST_ID_CONFLICT",
      status: 409,
      ...(existingOrderCode ? { existing_order_code: existingOrderCode } : {}),
    };
  }
  if (raw.startsWith("PRICE_CHANGED")) {
    const parsed = Number(raw.split(":")[1]);
    return {
      code: "PRICE_CHANGED",
      status: 409,
      ...(Number.isInteger(parsed) && parsed >= 0 ? { actual_total_iqd: parsed } : {}),
    };
  }
  if (raw.includes("INVALID_EXPECTED_TOTAL")) return { code: "INVALID_EXPECTED_TOTAL", status: 400 };
  if (raw.startsWith("INSUFFICIENT_STOCK")) return { code: "OUT_OF_STOCK", status: 400 };
  if (raw.includes("INVALID_IRAQI_PHONE")) return { code: "INVALID_PHONE", status: 400 };
  if (raw.includes("INVALID_CUSTOMER_NAME")) return { code: "INVALID_CUSTOMER_NAME", status: 400 };
  if (raw.includes("CART_EMPTY")) return { code: "CART_EMPTY", status: 400 };
  if (raw.includes("BRANCH_NOT_FOUND")) return { code: "BRANCH_NOT_FOUND", status: 400 };
  if (raw.includes("REQUEST_ID_REQUIRED")) return { code: "REQUEST_ID_REQUIRED", status: 400 };
  if (raw.includes("INVALID_ITEM_PAYLOAD")) return { code: "INVALID_ITEM_PAYLOAD", status: 400 };
  if (raw.includes("DELIVERY_ADDRESS_REQUIRED")) return { code: "ADDRESS_REQUIRED", status: 400 };
  if (raw.includes("VARIANT_NOT_FOUND")) return { code: "VARIANT_NOT_FOUND", status: 400 };
  if (raw.includes("DELIVERY_AREA_NOT_FOUND")) return { code: "INVALID_DELIVERY_AREA", status: 400 };
  if (raw.includes("MAX_QTY_PER_VARIANT_EXCEEDED") || raw.includes("MAX_ORDER_ITEMS_EXCEEDED")) {
    return { code: "MAX_QTY_EXCEEDED", status: 400 };
  }
  return { code: "INTERNAL_ERROR", status: 500 };
}

async function sendTelegramAlert(text: string): Promise<boolean> {
  const botToken = Deno.env.get("TELEGRAM_BOT_TOKEN");
  const chatId = Deno.env.get("TELEGRAM_CHAT_ID");
  if (!botToken || !chatId) return false;

  try {
    const res = await fetch(`https://api.telegram.org/bot${botToken}/sendMessage`, {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8" },
      body: JSON.stringify({
        chat_id: chatId,
        text,
        disable_web_page_preview: true,
      }),
      signal: AbortSignal.timeout(5000),
    });
    return res.ok;
  } catch {
    return false;
  }
}

export interface PlaceOrderDeps {
  createSupabase?: () => {
    rpc: (fn: string, params?: Record<string, unknown>) => Promise<{ data: unknown; error: { message?: string } | null }>;
    from: (table: string) => {
      update: (values: Record<string, unknown>) => {
        eq: (col: string, val: unknown) => Promise<{ error: { message?: string } | null }>;
      };
    };
  };
  sendTelegram?: (text: string) => Promise<boolean>;
  verifyCaptchaFn?: (token: string, ip: string) => Promise<{ ok: boolean; status: number; code: string }>;
}

export function createPlaceOrderHandler(deps: PlaceOrderDeps = {}) {
  const getSupabase = deps.createSupabase ?? (() => {
    const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
    return createClient(supabaseUrl, serviceKey) as unknown as NonNullable<PlaceOrderDeps["createSupabase"]> extends () => infer R ? R : never;
  });
  const sendTelegram = deps.sendTelegram ?? sendTelegramAlert;
  const checkCaptcha = deps.verifyCaptchaFn ?? verifyCaptcha;

  return async (req: Request): Promise<Response> => {
  const origin = req.headers.get("origin");
  if (origin && origin !== ALLOWED_ORIGIN) {
    return new Response(JSON.stringify({ error: "FORBIDDEN_ORIGIN" }), {
      status: 403,
      headers: { "Content-Type": "application/json; charset=utf-8", "Vary": "Origin" },
    });
  }

  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }
  if (req.method !== "POST") {
    return jsonResponse({ error: "METHOD_NOT_ALLOWED" }, 405);
  }

  const clientIp = extractClientIp(req);
  if (isRateLimited(clientIp)) {
    return jsonResponse({ error: "RATE_LIMITED" }, 429);
  }

  const contentLength = Number(req.headers.get("content-length") ?? "0");
  if (Number.isFinite(contentLength) && contentLength > MAX_BODY_BYTES) {
    return jsonResponse({ error: "PAYLOAD_TOO_LARGE" }, 413);
  }

  let body: Record<string, unknown>;
  try {
    const rawText = await req.text();
    if (new TextEncoder().encode(rawText).length > MAX_BODY_BYTES) {
      return jsonResponse({ error: "PAYLOAD_TOO_LARGE" }, 413);
    }
    body = JSON.parse(rawText);
  } catch {
    return jsonResponse({ error: "INVALID_JSON" }, 400);
  }

  if (typeof body.request_id !== "string" || !UUID_RE.test(body.request_id)) {
    return jsonResponse({ error: "INVALID_REQUEST_ID" }, 400);
  }
  if (
    typeof body.customer_name !== "string" ||
    body.customer_name.trim().length > 100 ||
    typeof body.customer_phone !== "string" ||
    body.customer_phone.length > 30
  ) {
    return jsonResponse({ error: "INVALID_CUSTOMER_FIELDS" }, 400);
  }
  if (typeof body.address_note === "string" && body.address_note.length > 300) {
    return jsonResponse({ error: "INVALID_ADDRESS_NOTE" }, 400);
  }
  if (typeof body.branch_slug === "string" && body.branch_slug.length > 64) {
    return jsonResponse({ error: "INVALID_BRANCH_SLUG" }, 400);
  }
  if (typeof body.turnstile_token === "string" && body.turnstile_token.length > 4096) {
    return jsonResponse({ error: "CAPTCHA_FAILED" }, 403);
  }
  const fulfillment = body.fulfillment ?? "delivery";
  if (fulfillment !== "delivery" && fulfillment !== "pickup") {
    return jsonResponse({ error: "INVALID_FULFILLMENT" }, 400);
  }

  let expectedTotalIqd: number | null = null;
  const requireExpectedTotal = (Deno.env.get("REQUIRE_EXPECTED_TOTAL") ?? "false").toLowerCase() === "true";
  if (body.expected_total_iqd === undefined || body.expected_total_iqd === null) {
    if (requireExpectedTotal) {
      return jsonResponse({ error: "EXPECTED_TOTAL_REQUIRED" }, 400);
    }
  } else {
    if (
      typeof body.expected_total_iqd !== "number" ||
      !Number.isInteger(body.expected_total_iqd) ||
      body.expected_total_iqd < 0
    ) {
      return jsonResponse({ error: "INVALID_EXPECTED_TOTAL" }, 400);
    }
    expectedTotalIqd = body.expected_total_iqd;
  }

  const items = body.items;
  if (!Array.isArray(items) || items.length === 0 || items.length > 50) {
    return jsonResponse({ error: "INVALID_ITEMS" }, 400);
  }
  for (const item of items) {
    const obj = item as Record<string, unknown>;
    const qty = Number(obj?.qty);
    if (!obj || typeof obj.variant_id !== "string" || !UUID_RE.test(obj.variant_id) || !Number.isInteger(qty) || qty < 1 || qty > 20) {
      return jsonResponse({ error: "INVALID_ITEM_ENTRY" }, 400);
    }
  }

  const captcha = await checkCaptcha(String(body.turnstile_token ?? ""), clientIp);
  if (!captcha.ok) {
    return jsonResponse({ error: captcha.code }, captcha.status);
  }

  try {
    const supabase = getSupabase();

    const { data, error } = await supabase.rpc("place_order", {
      p_request_id: body.request_id,
      p_branch_slug: typeof body.branch_slug === "string" ? body.branch_slug : "hay-al-wafaa",
      p_customer_name: body.customer_name,
      p_customer_phone: body.customer_phone,
      p_fulfillment: fulfillment,
      p_delivery_area_id: typeof body.delivery_area_id === "string" ? body.delivery_area_id : null,
      p_address_note: typeof body.address_note === "string" ? body.address_note : "",
      p_items: items,
      p_expected_total_iqd: expectedTotalIqd,
    });

    if (error) {
      console.error("place_order RPC failed:", error.message);
      const mapped = mapSqlError(error.message ?? "");
      return jsonResponse(
        {
          error: mapped.code,
          ...(mapped.actual_total_iqd !== undefined ? { actual_total_iqd: mapped.actual_total_iqd } : {}),
          ...(mapped.existing_order_code !== undefined ? { existing_order_code: mapped.existing_order_code } : {}),
        },
        mapped.status,
      );
    }

    const rpcData = data as Record<string, unknown> | null;
    if (!rpcData?.already_notified && rpcData?.notification_text && rpcData?.order_id) {
      const { data: claimed, error: claimErr } = await supabase.rpc("claim_order_notification", {
        p_order_id: rpcData.order_id,
        p_lease_seconds: 30,
      });
      if (!claimErr && claimed === true) {
        const sent = await sendTelegram(String(rpcData.notification_text));
        if (sent) {
          await supabase
            .from("orders")
            .update({ notified_at: new Date().toISOString() })
            .eq("id", rpcData.order_id);
        } else {
          await supabase.rpc("release_order_notification_claim", {
            p_order_id: rpcData.order_id,
          });
        }
      }
    }

    return jsonResponse(rpcData, 200);
  } catch (err) {
    console.error("Unexpected place-order error:", err);
    return jsonResponse({ error: "INTERNAL_ERROR" }, 500);
  }
  };
}

if (import.meta.main) {
  Deno.serve(createPlaceOrderHandler());
}
