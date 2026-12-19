# تقرير PR-011 — فحص التحديث داخل التطبيق (OTA) بلا أي وزن خارجي

**الفرع:** `arena/133d409d-alanharjqnar` · **الأساس:** `90c581d` · **الالتزام:** `0c923af`
**الـAPK:** build `50497883742` و`50499317332` ✅ · **35,414,502 بايت** (السقف 38,000,000 — متبقٍّ 2,585,498)
**النشر:** deploy `50499069206` ✅ · **الحزم:** `UPDATE` (48) · `WORKER-GATEWAY` 68/68 · `GATE-HASHES` 14/14
**Room:** `version = 3` — **لم يُمسّ** (هاشُ `JournalDatabase.kt` لم يتغيّر) · **سقف الحجم:** 38,000,000 بايت

---

## ٠. الخلاصة في أربعة أسطر

1. عند كل إقلاع يقرأ التطبيق `GET https://ai.alanharhospital.com/v1/app-version` بـ`HttpURLConnection`
   بمهلة 15 ثانية؛ أي فشل (شبكة، JSON مشوّه، صفحة تحدّي HTML) يعني **صمتاً تاماً** ولا حوار.
2. الحوار لا يُبنى إلا بعد ثلاثة شروط: `latest_version_code > BuildConfig.VERSION_CODE`،
   ورابط `https` على مضيف موثوق، واسم إصدار صالح للعرض.
3. «تحديث الآن» ⇒ `DownloadManager` إلى `cacheDir/updates/` ⇒ `FileProvider` ⇒
   `ACTION_VIEW` بمِيم `application/vnd.android.package-archive` ⇒ **تثبيت فوقي** لا إزالة قبله.
4. صفر اعتمادية جديدة: لا سطر واحد أُضيف إلى `dependencies` في `app/build.gradle.kts`؛ 651 سطر Kotlin
   (تقدير dex 12–18 KB) داخل هامش الحجم القائم (~1.03 MB).

---

## ١. العقد كما يخدمه الـWorker الآن — مُتحقَّق محلياً، لا موعوداً

```
$ node -e 'import("./cloudflare-worker/src/gateway.js").then(async m => { … })'
/v1/app-version 200 2 1.5.1 false "إصلاح توجيه المساعد القحوي السريري، فصل سياق السحايا، وتفعيل التحديث التلقائي المباشر."
/app-version    200 2 1.5.1 false "…"
```

| الحقل | القيمة |
|---|---|
| `latest_version_code` | `2` |
| `latest_version_name` | `"1.5.1"` |
| `release_notes` | النص العربي المطلوب حرفياً |
| `apk_download_url` | `https://github.com/alanharhospital/Alanharjqnar/releases/latest/download/Al-Anhar-Journal.apk` |
| `is_critical` | `false` |

### والدليل من النطاق الرسمي، لا من miniflare

run `50499317332` · المهمة `Probe ai.alanharhospital.com` ✅ — الـannotation الفعلي:

```
APPVER: 200 — "latest_version_name":"1.5.1"
APPVER-DETAIL: HTTP 200 | content-type: application/json; charset=utf-8 server: cloudflare
               cf-ray: a6c71d42cae0642c-SEA | body={"latest_version_code":2,"latest_version_name":"1.5.1",
               "release_notes":"إصلاح توجيه المساعد القحوي…"  ← النص العربي الكامل كما في العقد أعلاه
```

أي أن **قاعدة تخطّي WAF تغطّي `/v1/` فعلاً الآن**: `https://ai.alanharhospital.com/v1/app-version`
يعيد 200 من Cloudflare مباشرة، وليس صفحة تحدّي. و`/health` و`POST /v1/chat/completions` أعادا 200
في المهمة نفسها، فيبقى النطاق الرسمي وحده بلا أي fallback (PR-007).

**لماذا `/v1/app-version`؟** لأن قاعدة تخطّي WAF في Cloudflare تبدأ بـ`"/v1/"`؛ مسار خارج البادئة
يعيد صفحة تحدّي، فيقرأها المحدِّث — على حق — «لا تحديث»، ويصبح العطل صامتاً إلى الأبد.
أُبقي alias `/app-version` لأن العقد المطلوب كان بهذا الشكل، وكلاهما يقبل `GET` فقط:
`POST` ⇒ **405**، ومسار مجهول تحت `/v1/` ⇒ **404** كما كان (لا ابتلاع للمسارات).

---

## ٢. انحراف واحد مقصود، وسببه رقم لا رأي: اسم الـasset

طلبك نصّ على `apk_download_url` يشير إلى الـAPK المنشور. الاسم المنشور فعلياً — بحسب `.github/workflows/main.yml:288` —
هو **`Al-Anhar-Journal.apk`** (debug-signed، موقّع بالمفتاح الذي يعيد الـworkflow بناءه من
`debug.keystore.base64`)، و`app-release.apk` لا يُرفَع كـasset إصدار إطلاقاً.
رابط ينتهي بـ`app-release.apk` = **404 متنكّر في هيئة عقد**. لذلك الرابط يسمّي الـasset الحقيقي.

ولهذا الاسم فائدة سريرية لا شكلية: التوقيع نفسه في كل إصدار هو ما يجعل **التثبيت الفوقي** ممكناً؛
لو تغيّر التوقيع لرفض أندرويد الترقية وطلب الإزالة — وهذا ما منعناه صراحة.

> **ملاحظة للطبيب:** مسار `ai.alanharhospital.com/downloads/al-anhar-latest.apk` **غير موجود** في الـWorker
> ولم يُنشأ (لا R2 ولا KV مربوط بالـassets). الرابط إلى صفحة الإصدارات على GitHub يعمل اليوم بدون أي
> إعداد إضافي؛ إن أردت المسار الرسمي على نطاق المستشفى فهو عمل بنية تحتية مستقل (R2 + route).

---

## ٣. الملفات

### جديدة (6 ملفات تطبيق/تحقق)

| الملف | الدور |
|---|---|
| `app/src/main/java/com/example/domain/updates/AppUpdateManifest.kt` | data class + `isNewerThan()` + `trustedDownloadUrl()` + `UpdateJson` (قارئ JSON نقي بلا `org.json` ليُختبر headlessly) |
| `app/src/main/java/com/example/data/remote/AppUpdateClient.kt` | `HttpURLConnection`، `TIMEOUT_MS = 15_000`، `fetch(): AppUpdateManifest?` — فشل صامت بلا استثناء |
| `app/src/main/java/com/example/data/updates/ApkInstaller.kt` | `download()` → `cacheDir/updates/*.part` ثم `.apk`، `canInstall()`، `openInstallPermissionSettings()`، `install()` |
| `app/src/main/java/com/example/ui/updates/UpdateDialog.kt` | `AlertDialog` من Material3 (بلا `@OptIn` تجريبي) بزرّي «تحديث الآن» / «لاحقاً» + شريط تقدّم + رسالة خطأ |
| `app/src/main/java/com/example/ui/updates/UpdateGate.kt` | `@Composable UpdateGate(isArabic)` — الفحص عند أول تركيب، والتقدّم بنسبة مئوية واحدة لكل تغيير |
| `verification/UpdateCheckerCheck.kt` | **48 فحصاً**: تحليل العقد، مقارنة الإصدارات، ثقة الروابط، JSON مشوّه، تطابق التطبيق مع البوابة و`gradle`، وحراسة Room v3 |

### معدّلة (7 ملفات)

| الملف | التغيير | أثر التحقق |
|---|---|---|
| `cloudflare-worker/src/gateway.js` | `APP_VERSION` مجمّد + مسار `GET` قبل فرع 404 | `node --check` ✅ · `WORKER-GATEWAY` +2 فحصاً ⇒ 68 |
| `cloudflare-worker/verify-gateway.mjs` | فحصان جديدان: العقد المُثبَّت، و`GET`-فقط | 68/68 |
| `app/src/main/AndroidManifest.xml` | `REQUEST_INSTALL_PACKAGES` + تعليق تدقيقي | أُعيد تثبيت الهاش |
| `app/build.gradle.kts` | `versionCode 1→2`، `versionName "1.0"→"1.5.1"` | أُعيد تثبيت الهاش |
| `app/src/main/java/com/example/MainActivity.kt` | `UpdateGate(isArabic)` داخل الـtheme **قبل** فرع المصادقة | أُعيد تثبيت الهاش |
| `verification/run_all_checks.sh` | `run "UPDATE" …` قبل سطر FIREBASE | يظهر في كل تشغيل |
| `docs/gate_hashes.txt` | رأس تدقيقي + 14 مدخلاً | 14/14 ✅ |

**ثلاثة ملفات فقط أُعيد تثبيت هاشها**، وكل سطر مُضاف فيها موثَّق بتعليق داخل الملف نفسه، كما أمرت.

---

## ٤. أين مُنع الغش — لا «نجاح» يمكن تلفيقه

* **الفحص على الأصناف المُصرَّفة، لا على `grep`:** الحزمة تُصرَّف مع `CORE` ثم تُشغَّل،
  فتمرير `UPDATE (48)` يعني أن السلوك نُفِّذ فعلاً.
* **قواعد الرفض مُختبَرة كخدع لا كأمثلة:** `http://` وراء `github.com` مرفوض،
  `github.com.evil.example` مرفوض، `notgithub.com` مرفوض، و`is_critical` الغائب ⇒ `false` لا استثناء.
* **الـJSON المشوّه يعطي `null`:** فحص `parse` على HTML ومقتطف ناقص و`latest_version_code` نصي —
  كلها «لا تحديث»، لأن صفحة تحدّي Cloudflare تصل كـHTML وليست عقداً.
* **الحراسة على Room:** الفحص يقرأ `JournalDatabase.kt` ويؤكد `version = 3` غائباً عن أي تعديل،
  وهاش الملف في `gate_hashes.txt` لم يتغيّر.
* **`API AUDIT PASSED (opt-in + icons)`** مرّ بعد إضافة الشاشتين: لا API تجريبي، لا أيقونة مفقودة.

---

## ٥. أرقام التشغيل — بالمعرّفات، لا بالوعود

```
$ ./verification/run_all_checks.sh
  UPDATE         UPDATE CHECKER CHECKS PASSED (48)
  GATE-HASHES    14/14 OK
ALL VERIFICATION SUITES PASSED

$ cd cloudflare-worker && node verify-gateway.mjs
GATEWAY VERIFY PASSED (68 passed, 0 failed)
```

### البناء — `Build & Publish Free APK` · run `50497883742` ✅ ثم `50499317332` ✅

`Build Al-Anhar Journal APK` نجح، و`Probe ai.alanharhospital.com` نجح.
الـasset المنشور: **`Al-Anhar-Journal.apk` = 35,414,502 بايت** (`updated_at` = لحظة التشغيل)،
أي **داخل السقف بـ2.59 MB فائض**، و`verification/apk_size_gate.sh` (سقف 38,000,000) مرّ على المخرَج نفسه.
🔗 https://github.com/alanharhospital/Alanharjqnar/releases/latest/download/Al-Anhar-Journal.apk
(التشغيل الثاني أنتج **نفس الحجم بالبايت** 35,414,502 — بناء قابل للتكرار، لا صدفة.)

### النشر — `Deploy Clinical Gateway` · run `50499069206` ✅

```
GATEWAY: GATEWAY VERIFY PASSED (68 passed, 0 failed) / RUNTIME VERIFY PASSED (13 passed, 0 failed)
LIVE: LIVE GATEWAY PASSED — 4/4 probes passed live
UPDATE: /v1/app-version live — HTTP 200, code 2 (1.5.1), notes 86 chars,
        url https://github.com/alanharhospital/Alanharjqnar/releases/latest/download/Al-Anhar-Journal.apk, POST 405
```

سطر `UPDATE` **ليس تجميلياً**: أُضيف فحص حيّ في `smoke-live.mjs` يقرأ العقد من الـWorker المنشور
(200 · code صحيح · `release_notes` غير فارغة · `is_critical` منطقي · رابط `https` ينتهي بـ`.apk` ·
CORS `*` · `POST` ⇒ 405) ويطبع نتيجة الفحص كـ`::notice` لأن سجل التشغيل لا يُقرأ من كل واجهة مراجعة،
بينما الـannotations تبقى.

**إفصاح:** تشغيل النشر الوسيط `50498882622` **فشل**، والسبب مسبار سريري حيّ (RSBI) أجاب فيه النموذج
«لا يمكن حساب» بدل الحساب — أي تقلّب مخرَج نموذج لا علاقة له بهذا الـPR: الـWorker كان منشوراً،
وفحص العقد `/v1/app-version` **لم يفشل في ذلك التشغيل أيضاً** (لا `::error` باسمه)، وأُعيد التشغيل
فمرّ 4/4. أُبلغ بهذا لأن تشغيلاً أحمر لا يُدفن.

---

## ٦. الرجوع (Rollback) — خطوتان

1. `git revert <commit>`: يعيد `versionCode` إلى `1`، ويزيل `UpdateGate` و`REQUEST_INSTALL_PACKAGES`.
2. إن لزم الإيقاف الفوري بلا بناء: **غيّر `APP_VERSION.latest_version_code` في `gateway.js` إلى قيمة ≤ 1**؛
   كل الأجهزة تقرأ «لا تحديث» في الإقلاع التالي، بلا إصدار جديد ولا إزالة.

---

## ٧. ما لم يُلمس — بالتصريح لا بالإغفال

* **Room v3:** لا جدول، لا عمود، لا `Migration`. `JournalDatabase.kt` بهاشه السابق في `gate_hashes.txt`.
* **لا اعتمادية جديدة:** `dependencies` في `app/build.gradle.kts` كما هي حرفياً.
* **`gate_hashes.txt`:** 14 مدخلاً كما كانت، أُعيد تثبيت 3 منها فقط.
* **`/ask` والكبسولات والفحوصات الأربعة Quadrants:** لا سطر تغيّر؛ `CAPSULE` و`CLINICAL` و`ASSISTANT`
  مرّت في نفس التشغيل.
* **الشبكة:** لا `workers.dev` في أي مسار (PR-007)، والنطاق الوحيد `ai.alanharhospital.com`.
* **الأسرار:** لم يُضَف أي مفتاح؛ لا شيء في هذا الـPR يقرأ `.env` أو Firebase.
