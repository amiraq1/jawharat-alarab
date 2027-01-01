# مول جوهرة العرب — الحزمة الموحّدة للويب والخلفية (v2.2)

حزمة موحّدة لنطاق **`https://jawharat-alarab.amnabd.com/`** تضم الواجهة الخفيفة (`index.html` + `mobile.css` + `assets/*.webp` + `robots.txt` + `sitemap.xml` + `_headers`) بالإضافة إلى ملفات الخلفية الكاملة داخل `supabase/` لأغراض التدقيق الأمني الشامل والنشر المباشر.

## خطوات النشر الموحّد على `https://jawharat-alarab.amnabd.com/`
1. **Cloudflare Turnstile:** أضف `jawharat-alarab.amnabd.com` في Allowed Hostnames.
2. **أسرار Supabase (`gzabhpiglfabergznjoj`):**
   ```bash
   supabase secrets set \
     CAPTCHA_MODE="turnstile" \
     TURNSTILE_SECRET_KEY="YOUR_TURNSTILE_SECRET" \
     TURNSTILE_ALLOWED_HOSTNAME="jawharat-alarab.amnabd.com" \
     CORS_ALLOWED_ORIGIN="https://jawharat-alarab.amnabd.com"
   supabase functions deploy place-order --no-verify-jwt
   ```
3. **الواجهة على Cloudflare Pages:** ضع المفتاحين العامين (`SUPABASE_ANON_KEY` و`TURNSTILE_SITE_KEY`) في `DEFAULT_CONFIG` داخل `index.html`، وارفع ملفات الجذر (`index.html`, `mobile.css`, `assets/`, `manifest.webmanifest`, `robots.txt`, `sitemap.xml`, `_headers`) إلى Cloudflare Pages.
