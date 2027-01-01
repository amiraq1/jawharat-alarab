/**
 * Cloudflare Pages Middleware: injects public runtime config into HTML responses
 * from context.env (SUPABASE_URL, SUPABASE_ANON_KEY, TURNSTILE_SITE_KEY, BRANCH_SLUG)
 * without storing keys in Git or altering DEFAULT_CONFIG in source control.
 *
 * Requires Git integration or Wrangler deployment (Direct Upload of web/ alone
 * does not deploy functions/).
 */

const FALLBACK_CONFIG = {
  SUPABASE_URL: "https://gzabhpiglfabergznjoj.supabase.co",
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

function isServiceRoleJwt(token) {
  const parts = token.split(".");
  if (parts.length !== 3) return false;
  try {
    const b64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const pad = b64.length % 4 === 0 ? "" : "=".repeat(4 - (b64.length % 4));
    const payload = JSON.parse(atob(b64 + pad));
    return payload && payload.role === "service_role";
  } catch {
    return false;
  }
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
    config.SUPABASE_URL = url.replace(/\/$/, "");
    hasOverride = true;
  }

  const anonKey = sanitizePublicString(env.SUPABASE_ANON_KEY);
  if (anonKey && !isServiceRoleJwt(anonKey)) {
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
  if (!pattern.test(html)) {
    return new Response(html, {
      status: response.status,
      statusText: response.statusText,
      headers: response.headers
    });
  }

  const serialized = JSON.stringify(config).replace(/</g, "\\u003c");
  const updatedHtml = html.replace(pattern, () => `const DEFAULT_CONFIG = ${serialized};`);

  const headers = new Headers(response.headers);
  headers.delete("content-length");

  return new Response(updatedHtml, {
    status: response.status,
    statusText: response.statusText,
    headers
  });
}
