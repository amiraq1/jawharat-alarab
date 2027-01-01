import assert from "node:assert/strict";
import { onRequest, buildPublicRuntimeConfig } from "../../functions/_middleware.js";

const SAMPLE_HTML = `<!DOCTYPE html>
<html>
<head><title>Test</title></head>
<body>
<script>
const DEFAULT_CONFIG = {
  SUPABASE_URL: "https://gzabhpiglfabergznjoj.supabase.co",
  SUPABASE_ANON_KEY: "",
  TURNSTILE_SITE_KEY: "",
  BRANCH_SLUG: "hay-al-wafaa"
};
</script>
</body>
</html>`;

function makeContext({ method = "GET", contentType = "text/html; charset=utf-8", body = SAMPLE_HTML, env = {} } = {}) {
  return {
    request: new Request("https://preview.example.pages.dev/", { method }),
    env,
    next: async () => new Response(body, { status: 200, headers: { "content-type": contentType, "content-length": String(Buffer.byteLength(body)) } })
  };
}

// 1. Non-HTML assets pass through untouched
{
  const res = await onRequest(makeContext({
    contentType: "text/css; charset=utf-8",
    body: "body{color:red}",
    env: { SUPABASE_ANON_KEY: "anon-123" }
  }));
  assert.equal(await res.text(), "body{color:red}");
}

// 2. Missing env vars preserves local preview fallback
{
  const res = await onRequest(makeContext({ env: {} }));
  const text = await res.text();
  assert.ok(text.includes('SUPABASE_ANON_KEY: ""'));
}

// 3. Valid public env vars are safely serialized into DEFAULT_CONFIG
{
  const res = await onRequest(makeContext({
    env: {
      SUPABASE_URL: "https://staging.supabase.co/",
      SUPABASE_ANON_KEY: "public-anon-key-123",
      TURNSTILE_SITE_KEY: "1x00000000000000000000AA"
    }
  }));
  const text = await res.text();
  assert.ok(text.includes('"SUPABASE_URL":"https://staging.supabase.co"'));
  assert.ok(text.includes('"SUPABASE_ANON_KEY":"public-anon-key-123"'));
  assert.ok(text.includes('"TURNSTILE_SITE_KEY":"1x00000000000000000000AA"'));
  assert.equal(res.headers.get("content-length"), null);
}

// 4. Rejects service_role JWT and non-https URLs, and escapes </script>
{
  const headerB64 = Buffer.from(JSON.stringify({ alg: "HS256", typ: "JWT" })).toString("base64url");
  const payloadB64 = Buffer.from(JSON.stringify({ role: "service_role" })).toString("base64url");
  const fakeServiceRoleJwt = `${headerB64}.${payloadB64}.sig`;

  const { config } = buildPublicRuntimeConfig({
    SUPABASE_URL: "http://insecure.example.com",
    SUPABASE_ANON_KEY: fakeServiceRoleJwt,
    TURNSTILE_SITE_KEY: "0x</script><script>alert(1)</script>"
  });
  assert.equal(config.SUPABASE_URL, "https://gzabhpiglfabergznjoj.supabase.co");
  assert.equal(config.SUPABASE_ANON_KEY, "");

  const res = await onRequest(makeContext({
    env: { TURNSTILE_SITE_KEY: "0x</script>" }
  }));
  const text = await res.text();
  assert.ok(!text.includes("0x</script>"), "Must escape '<' inside serialized JSON");
  assert.ok(text.includes("\\u003c/script>"));
}

console.log("PASS: Cloudflare Pages _middleware.js public config injection & safety checks");
