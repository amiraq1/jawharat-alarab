# جوهرة العرب — فرع حي الوفاء (Kotlin / Compose Multiplatform + Supabase)

حزمة المشروع الأولي (الإصدار **v1.6 — جاهز للإطلاق**) لتطبيق تسوق **مول جوهرة العرب (فرع حي الوفاء - النجف الأشرف)** باستخدام **Kotlin / Compose Multiplatform** (Android أولاً + جاهزية iOS) و**Supabase**.

## خطوات التشغيل السريع

### 1) تجهيز Supabase
1. افتح **SQL Editor** وشغّل `supabase/migrations/001_initial_schema.sql` على قاعدة جديدة (وللترقية من قاعدة v1.1/v1.2 عبر Supabase CLI شغّل `002_upgrade_hardening.sql`؛ أما مستخدمو SQL Editor فقط فيمكنهم إعادة تشغيل `001_initial_schema.sql` مباشرة لأنه آمن للتكرار).
2. تحقّق من صلاحيات `place_order` في **SQL Editor** (يجب أن يرجع `false` في العمودين):
   ```sql
   select p.oid::regprocedure,
          has_function_privilege('anon', p.oid, 'execute') as anon,
          has_function_privilege('authenticated', p.oid, 'execute') as authenticated
   from pg_proc p
   where p.proname = 'place_order'
     and p.pronamespace = 'public'::regnamespace;
   ```
3. **مهم قبل الإطلاق:** استبدل الرقم الوهمي `9647800000000` في جدول `branches` برقم واتساب فرع حي الوفاء الفعلي.
4. من **Authentication → Providers → Email** عطّل **Allow new users to sign up**.
5. أنشئ Cloudflare Turnstile widget وأضف نطاقك (مثلاً `jawharatalarab.app`) إلى **Allowed Hostnames**، وتأكد من مطابقته مع `TURNSTILE_ALLOWED_HOSTNAME` في أسرار Supabase و`TURNSTILE_BASE_URL` في التطبيق، ثم انشر دالة `place-order`:
   ```bash
   supabase secrets set \
     CAPTCHA_MODE="turnstile" \
     TURNSTILE_SECRET_KEY="YOUR_TURNSTILE_SECRET" \
     TURNSTILE_ALLOWED_HOSTNAME="jawharatalarab.app" \
     TELEGRAM_BOT_TOKEN="YOUR_TELEGRAM_BOT_TOKEN" \
     TELEGRAM_CHAT_ID="YOUR_STAFF_GROUP_CHAT_ID"
   supabase functions deploy place-order --no-verify-jwt
   ```

### 2) البناء التلقائي على GitHub Actions (Debug + Release R8)
1. ارفع المشروع إلى GitHub وأضف في **Settings → Secrets → Actions**:
   - `SUPABASE_URL`
   - `SUPABASE_ANON_KEY`
   - `TURNSTILE_SITE_KEY` (إلزامي عند ضبط `SUPABASE_URL`؛ يفشل البناء تلقائياً إذا كان فارغاً إلا عند تمرير `ALLOW_NO_TURNSTILE_DEV=true`)
   - ويمكنك ضبط `TURNSTILE_BASE_URL` في **Variables → Actions** إذا اختلف نطاقك عن `https://jawharatalarab.app`.
2. يشغّل `android-ci.yml` اختبارات الوحدة ويبني **Debug APK** و**Release APK (مع R8/ProGuard)** تلقائياً، ويمكن تشغيل `ios-ci.yml` يدوياً من تبويب Actions لبناء إطار iOS Simulator.
3. المشروع يحتوي على Gradle Wrapper (`gradlew` / `gradlew.bat`) مثبّت على Gradle 8.10.2، فيمكن البناء محلياً بدون تثبيت Gradle:
   ```bash
   ./gradlew :composeApp:testDebugUnitTest
   ./gradlew :composeApp:assembleDebug
   ```
   على Windows: `gradlew.bat :composeApp:assembleDebug`.

### 3) تقارير المراجعة الهندسية
راجع مجلد [`docs/`](docs/) للتقارير الكاملة (المعمارية، الأمان، الأداء، الاختبارات، خارطة الطريق، جاهزية الإطلاق).

> **وضع تجريبي محلي (Demo Fallback):** إذا لم تضبط `SUPABASE_URL` بعد، يعمل التطبيق تلقائياً ببيانات تجريبية محلية لتجربة كامل الشاشات، وعند ربط Supabase لاحقاً تُمسح السلة والطلبات التجريبية تلقائياً.
