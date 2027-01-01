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

function makeJwt(role) {
  const headerB64 = Buffer.from(JSON.stringify({ alg: "HS256", typ: "JWT" })).toString("base64url");
  const payloadB64 = Buffer.from(JSON.stringify({ role })).toString("base64url");
  return `${headerB64}.${payloadB64}.sig`;
}

function makeContext({ method = "GET", contentType = "text/html; charset=utf-8", body = SAMPLE_HTML, env = {} } = {}) {
  return {
    request: new Request("https://preview.example.pages.dev/", { method }),
    env,
    next: async () => new Response(body, {
      status: 200,
      headers: {
        "content-type": contentType,
        "content-length": String(Buffer.byteLength(body)),
        "etag": '"static-origin-etag"',
        "last-modified": "Fri, 01 Jan 2027 00:00:00 GMT"
      }
    })
  };
}

// 1. Non-HTML assets pass through untouched (including validators)
{
  const res = await onRequest(makeContext({
    contentType: "text/css; charset=utf-8",
    body: "body{color:red}",
    env: { SUPABASE_ANON_KEY: "sb_publishable_12345678" }
  }));
  assert.equal(await res.text(), "body{color:red}");
  assert.equal(res.headers.get("etag"), '"static-origin-etag"');
}

// 2. Missing env vars preserves local preview fallback
{
  const res = await onRequest(makeContext({ env: {} }));
  const text = await res.text();
  assert.ok(text.includes('SUPABASE_ANON_KEY: ""'));
}

// 3. Valid public env vars (sb_publishable_ & anon JWT) are injected, validators stripped, and security/CSP headers applied
{
  const anonJwt = makeJwt("anon");
  const res = await onRequest(makeContext({
    env: {
      SUPABASE_URL: "https://staging-proj.supabase.co/rest/v1",
      SUPABASE_ANON_KEY: anonJwt,
      TURNSTILE_SITE_KEY: "1x00000000000000000000AA"
    }
  }));
  const text = await res.text();
  assert.ok(text.includes('"SUPABASE_URL":"https://staging-proj.supabase.co"'));
  assert.ok(text.includes(`"SUPABASE_ANON_KEY":"${anonJwt}"`));
  assert.ok(text.includes('"TURNSTILE_SITE_KEY":"1x00000000000000000000AA"'));
  assert.equal(res.headers.get("content-length"), null);
  assert.equal(res.headers.get("etag"), null, "Stale ETag must be removed when HTML is mutated");
  assert.equal(res.headers.get("last-modified"), null, "Stale Last-Modified must be removed when HTML is mutated");
  assert.equal(res.headers.get("cache-control"), "public, max-age=0, must-revalidate");
  assert.equal(res.headers.get("x-frame-options"), "DENY");
  assert.equal(res.headers.get("x-content-type-options"), "nosniff");
  const csp = res.headers.get("content-security-policy") || "";
  assert.ok(csp.includes("connect-src 'self' https://gzabhpiglfabergznjoj.supabase.co https://staging-proj.supabase.co https://challenges.cloudflare.com"));
  assert.ok(csp.includes("img-src 'self' data: https://gzabhpiglfabergznjoj.supabase.co https://staging-proj.supabase.co"));

  const pubRes = buildPublicRuntimeConfig({ SUPABASE_ANON_KEY: "sb_publishable_AbCdEf123456" });
  assert.equal(pubRes.config.SUPABASE_ANON_KEY, "sb_publishable_AbCdEf123456");
}

// 4. Allowlist rejects sb_secret_, sbp_, unknown strings, service_role/non-anon JWTs, and non-https URLs, and escapes </script>
{
  for (const badKey of ["sb_secret_abc123", "SB_SECRET_UPPER", "sbp_12345", "arbitrary-unknown-string", makeJwt("service_role"), makeJwt("supabase_admin"), "not.a.validjwt"]) {
    const { config } = buildPublicRuntimeConfig({
      SUPABASE_URL: "http://insecure.example.com",
      SUPABASE_ANON_KEY: badKey
    });
    assert.equal(config.SUPABASE_URL, "https://gzabhpiglfabergznjoj.supabase.co");
    assert.equal(config.SUPABASE_ANON_KEY, "", `Must reject non-allowlisted key: ${badKey}`);
  }

  const res = await onRequest(makeContext({
    env: { SUPABASE_ANON_KEY: "sb_secret_should_never_leak", TURNSTILE_SITE_KEY: "0x</script>" }
  }));
  const text = await res.text();
  assert.ok(!text.includes("sb_secret_should_never_leak"), "sb_secret_ must NEVER appear in HTML");
  assert.ok(!text.includes("0x</script>"), "Must escape '<' inside serialized JSON");
  assert.ok(text.includes("\\u003c/script>"));
}

console.log("PASS: Cloudflare Pages _middleware.js public config injection & safety checks");
