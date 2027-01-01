/**
 * Cloudflare Pages Middleware: injects public runtime config into HTML responses
 * from context.env (SUPABASE_URL, SUPABASE_ANON_KEY, TURNSTILE_SITE_KEY, BRANCH_SLUG)
 * without storing keys in Git or altering DEFAULT_CONFIG in source control.
 *
 * Also applies security & cache headers directly on middleware-generated HTML
 * responses (because Cloudflare Pages does not apply _headers to Function responses)
 * and dynamically includes the configured SUPABASE_URL origin in CSP.
 *
 * Requires Git integration or Wrangler deployment (Direct Upload of web/ alone
 * does not deploy functions/).
 */

const DEFAULT_SUPABASE_ORIGIN = "https://gzabhpiglfabergznjoj.supabase.co";

const FALLBACK_CONFIG = {
  SUPABASE_URL: DEFAULT_SUPABASE_ORIGIN,
  SUPABASE_ANON_KEY: "",
  TURNSTILE_SITE_KEY: "",
  BRANCH_SLUG: "hay-al-wafaa"
};

function isValidHttpsUrl(value) {
  if (typeof value !== "string") return false;
  const trimmed = value.trim();
  if (!trimmed) return false;
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === "https:" && Boolean(parsed.hostname);
  } catch {
    return false;
  }
}

function isDisallowedSecretKey(token) {
  const lower = token.toLowerCase();
  if (lower.startsWith("sb_secret_") || lower.startsWith("sbp_")) {
    return true;
  }
  const parts = token.split(".");
  if (parts.length === 3) {
    try {
      const b64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
      const pad = b64.length % 4 === 0 ? "" : "=".repeat(4 - (b64.length % 4));
      const payload = JSON.parse(atob(b64 + pad));
      if (!payload || payload.role !== "anon") {
        return true;
      }
    } catch {
      return true;
    }
  }
  return false;
}

function sanitizePublicString(value) {
  if (typeof value !== "string") return "";
  const trimmed = value.trim();
  if (!trimmed || /[\r\n\0]/.test(trimmed)) return "";
  return trimmed;
}

export function buildPublicRuntimeConfig(env = {}) {
  const config = { ...FALLBACK_CONFIG };
  let hasOverride = false;

  const url = sanitizePublicString(env.SUPABASE_URL);
  if (url && isValidHttpsUrl(url)) {
    config.SUPABASE_URL = new URL(url).origin;
    hasOverride = true;
  }

  const anonKey = sanitizePublicString(env.SUPABASE_ANON_KEY);
  if (anonKey && !isDisallowedSecretKey(anonKey)) {
    config.SUPABASE_ANON_KEY = anonKey;
    hasOverride = true;
  }

  const turnstileKey = sanitizePublicString(env.TURNSTILE_SITE_KEY);
  if (turnstileKey) {
    config.TURNSTILE_SITE_KEY = turnstileKey;
    hasOverride = true;
  }

  const branchSlug = sanitizePublicString(env.BRANCH_SLUG);
  if (branchSlug) {
    config.BRANCH_SLUG = branchSlug;
    hasOverride = true;
  }

  return { config, hasOverride };
}

export function buildSecurityHeaders(existingHeaders, supabaseOrigin) {
  const headers = new Headers(existingHeaders);
  headers.delete("content-length");

  const origins = Array.from(new Set([DEFAULT_SUPABASE_ORIGIN, supabaseOrigin].filter(Boolean))).join(" ");
  const csp = [
    "default-src 'self'",
    "script-src 'self' 'unsafe-inline' https://challenges.cloudflare.com",
    "style-src 'self' 'unsafe-inline'",
    "font-src 'self'",
    `img-src 'self' data: ${origins}`,
    `connect-src 'self' ${origins} https://challenges.cloudflare.com`,
    "frame-src https://challenges.cloudflare.com",
    "base-uri 'self'",
    "form-action 'self'"
  ].join("; ");

  headers.set("Cache-Control", "public, max-age=0, must-revalidate");
  headers.set("X-Content-Type-Options", "nosniff");
  headers.set("X-Frame-Options", "DENY");
  headers.set("Referrer-Policy", "strict-origin-when-cross-origin");
  headers.set("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
  headers.set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
  headers.set("Content-Security-Policy", csp);

  return headers;
}

export async function onRequest(context) {
  const { request, env } = context;
  if (request.method !== "GET" && request.method !== "HEAD") {
    return context.next();
  }

  const response = await context.next();
  const contentType = response.headers.get("content-type") || "";
  if (!contentType.toLowerCase().includes("text/html")) {
    return response;
  }

  const { config, hasOverride } = buildPublicRuntimeConfig(env);
  if (!hasOverride) {
    return response;
  }

  const html = await response.text();
  const pattern = /const DEFAULT_CONFIG\s*=\s*\{[\s\S]*?\};/;
  const headers = buildSecurityHeaders(response.headers, config.SUPABASE_URL);

  if (!pattern.test(html)) {
    return new Response(html, {
      status: response.status,
      statusText: response.statusText,
      headers
    });
  }

  const serialized = JSON.stringify(config).replace(/</g, "\\u003c");
  const updatedHtml = html.replace(pattern, () => `const DEFAULT_CONFIG = ${serialized};`);

  return new Response(updatedHtml, {
    status: response.status,
    statusText: response.statusText,
    headers
  });
}
