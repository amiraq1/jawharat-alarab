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
3. **الواجهة على Cloudflare Pages:** ضع المفتاحين العامين (`SUPABASE_ANON_KEY` و`TURNSTILE_SITE_KEY`) في `DEFAULT_CONFIG` داخل `index.html` عند الرفع المباشر، **أو** انشر عبر Git integration / Wrangler مع ضبط متغيرات البيئة العامة (`SUPABASE_URL`, `SUPABASE_ANON_KEY`, `TURNSTILE_SITE_KEY`) ليحقنها `functions/_middleware.js` في وقت التشغيل دون حفظها في Git (ملاحظة: Direct Upload لمجلد `web/` وحده لا يرفع مجلد `functions/` في جذر المستودع).

## بناء ملف Tailwind CSS الثابت
عند تعديل أصناف Tailwind داخل `web/index.html` أعد بناء الملف المصغّر من جذر المستودع:
```bash
npx tailwindcss@3.4.17 -c tailwind.config.js -i tailwind.input.css -o web/assets/tailwind.<hash>.css --minify
```
ثم حدّث اسم الملف في `<link rel="stylesheet" href="assets/tailwind.<hash>.css" />` داخل `web/index.html`.
