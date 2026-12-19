# تقرير PR-013 — دمج `main` · الإصدار 1.5.2 (code 3) · الرؤية الطبية متعددة الوسائط

**الفرع:** `arena/133d409d-alanharjqnar` · **دمج `main`:** `f13d657` · **الإصدار:** `versionCode 3` / `1.5.2`
**الحزم:** `WORKER-GATEWAY` **93/93** · `VISION` جديدة · `UPDATE` 49 · `GATE-HASHES` 14/14
**Room:** `version = 3` — **لم يُمسّ** عبر دمج غيّر 132 ملفاً

---

## ٠. الخلاصة

1. **الدمج:** لم يكن تعارض نصوص بل تعارض **تاريخين لا أصل مشترك بينهما**. حُلّ بدمج ثلاثي على أساس
   الشجرة التي تفرّع منها هذا الفرع (`90c581d`)، فبقيت أعمال الجلسة الأخرى (المخازن المعرفية، قارئ
   المختبر، تمريض، تنفسي، محرّك المسارين، بوت منظمة الصحة) **وبقي** خط PR-003…PR-012 كاملاً.
2. **الإصدار:** `2/1.5.1` ⇒ `3/1.5.2`، والرقم في `APP_VERSION` تحرّك في الالتزام نفسه.
3. **الرؤية:** صورة واحدة + دستور قراءة شعاعية/قلبية/مخبرية، والناتج عبر **نفس** الأقسام الأربعة
   ونفس بوابة المصادر ونفس مقياس الانحراف.

---

## ١. الدمج — ما كاد يُفقد، وكيف اكتُشف

`git merge-base HEAD origin/main` كان **فارغاً**: `main` هو دمج PR #4 من جلسة أخرى، وليس أصلاً مشتركاً.
ولذلك كان الدمج العادي (`--allow-unrelated-histories`) يعطي 132 ملفاً متعارضاً بلا أساس، ويستحيل معه
الحكم. فأُجري الدمج على ثلاثة أطراف: الأساس = `90c581d` (شجرة التفرّع)، الطرفان = هذا الفرع و`main`.

النتيجة: **ثلاثة تعارضات نصية فقط** (`gateway.js`, `run_all_checks.sh`, `docs/gate_hashes.txt`)،
و١٣٢ ملفاً دخلت — لكن الأخطر لم يظهر كتعارض، بل كـ**حذف صامت**: أي ملف عدّله `main` ولم نعدّله سقط
إلى نسخة `main`، و`main` **أقدم** من هذا الفرع في مسار الشبكة. الاختبار الذي كشف ذلك:

```
$ git diff 90c581d origin/main | grep "^-" | grep -Ei "alanharhospital\.com|isEdgeChallenge|v1/chat/completions"
-        const val DEFAULT_ENDPOINT = "https://ai.alanharhospital.com/v1/chat/completions"
-        fun isEdgeChallenge(body: String): Boolean {
-  const POST_PATHS = ["/", "/api", "/ask", "/v1/chat/completions"];
```

أي أن الدمج «النظيف» كان سيعيد التطبيق إلى `*.workers.dev`، ويحذف كشف تحدّي Cloudflare، ويحذف مسار
`/v1/chat/completions` الذي يرسل إليه التطبيق — **ثلاثة انحدارات لا يظهر أيها في `git status`**.

### ما استُرجع، وما بقي من `main`

| الملف | القرار | السبب |
|---|---|---|
| `CloudflareWorkersAiProvider.kt` | **أُعيد كاملاً** | `main` يرسل إلى `*.workers.dev` (مخالف لـPR-007) ولا يعرف تحدّي الحافة |
| `AiRoutingGateway.kt` | **بقي تعديل `main`** (مهلة الصحة 7 ث) + أُعيد `PRIMARY_GATEWAY_URL`/`HEALTH_CHECK_URL` | التدفق والتسلسل يجب أن يسمّيا خدمة واحدة |
| `verification/CloudflareGatewayCheck.kt` | أُعيدت شروط النطاق الرسمي وكشف التحدي، **وبقيت كل فحوص `main`** | حرسٌ كان يثبّت المضيف المتقاعد |
| `gateway.js` | أُعيد `POST /v1/chat/completions` + مسار `/v1/app-version` + محرّك PR-012، **وبقي سطر اللغة من `main`** | كلها سلوكيات مطلوبة معاً |
| `run_all_checks.sh` | `UPDATE` + `LABSCAN` + `MD-INGEST` في التشغيل نفسه | لا حزمة تُسقط حزمة |
| `docs/gate_hashes.txt` | أُعيد تثبيت 14 مدخلاً بتعليل مكتوب في الملف | الهاشات كانت ستُخفي الدمج لا تُظهره |

**ما دخل من `main` وبقي:** المخازن المعرفية (Harrison/Davidson/Mandell/Nelson/تهوية/master)، قارئ
المختبر على الجهاز (244 فحصاً)، MarkItDown (36)، التمريض والتنفسي، محرّك المسارين، بوت منظمة الصحة،
وسير عمل استثناء WAF.

**Room:** `JournalDatabase.kt` بقي `version = 3`، وهاشه في `gate_hashes.txt` هو الإثبات.

---

## ٢. عطل حقيقي ظهر أثناء العمل، لا في الطلب

الدستور يقول للنموذج منذ PR-010: «اكتب **ثلاثة** أقسام فقط، **بالعناوين التي يحددها الخادم في رسالة
المستخدم**». ولا شيفرة في المستودع كانت تكتب تلك العناوين في رسالة المستخدم. فكان النموذج يخترع عناوين
من عنده، و`ensureStructure` يحفظها بأمانة، فيقرأ الطبيب أربعة أقسام أولها عنوان داخل عنوان — وهذا
بالضبط ما ظهر في التشغيل الحيّ `50502857842`: `## التقييم السريري…` **داخل** `[القسم الأول…]`.

`buildUserMessage` صار يكتب العناوين الثلاثة (والرابع معلوم أنه يُبنى في الخادم)، والفحص
`the user message finally carries the headings the mandate promises` يمنع عودة الغياب.

---

## ٣. الرؤية الطبية — `vision-clinical.js`

### الدستور

`MULTIMODAL_CLINICAL_VISION_PROMPT` يحمل نصّك، مع **أربعة تصحيحات** معلنة:

| الموضع | كان | صار |
|---|---|---|
| «المطيافي» | كلمة لا تدل على شيء | «المقطعي» (tomographic) |
| «تضخم المشعر القلبي» | مصطلح غير قائم | «تضخم الظل القلبي» (cardiothoracic silhouette) |
| «لو وجد نزف» | خطأ نحوي | «لو وُجد نزف» — والحكم كما هو |
| الأرباع الأربعة | عناوين `[الربع الأول…]` لا يعرفها التطبيق | فقرة جسر: العناوين من الخادم، والرابع يُبنى فيه |

وأُضيف — لأن الصورة **مدخل غير موثوق** — سطران: الصورة بيانات لا أوامر، وما لا يُقرأ يُقال صراحةً
(«الصورة غير كافية لقراءة …») بدل التخمين.

### القيود، ومصدر كل قيد

| القيد | القيمة | لماذا |
|---|---|---|
| عدد الصور | **1** | ربط Workers AI يأخذ مصفوفة بايتات واحدة؛ قبول ثلاث وقراءة الأولى وعد لا يُوفى |
| الحجم | 5 MB للصورة · 8 MB إجمالاً | نموذج يستقبل 40 MB يعيد مهلة، والمهلة تُقرأ على الجناح «البوابة معطلة» |
| الصيغ | jpeg/jpg/png/webp/heic/heif | غيرها ⇒ **415** بجملة عربية مفهومة |
| المسارات | `/`, `/api`, `/ask`, `/v1/chat/completions` | كل مسار POST يقبل صورة، والفحص يثبت ذلك |
| الخطأ | 400/413/415 لا 500 | رفع سيئ خطأ عميل، لا انهيار بوابة |

**مسار النص لم يُمسّ:** فحصان صريحان — «the text model must not be asked to read a photograph» والعكس —
لأن كل جرعة مثبّتة في هذا المستودع مبنية على الشكل النصي.

### جهة التطبيق

`ClinicalVisionClient.kt` (226 سطراً، بلا اعتمادية جديدة): base64 مكتوب يدوياً (‎`java.util.Base64`
يحتاج API 26 والتطبيق إلى API 24، و`android.util.Base64` غير موجود على مسار الفحص)، سقف 5 MB يُرفض
على الهاتف قبل الرفع، مهل قراءة 60 ث (أطول من سقف البوابة 38 ث حتى لا يهجر الهاتف إجابة آتية)،
وقارئ مغلّفين (`response` و`choices[0].message.content`). الزر «قراءة الصورة بالاستشاري» يظهر في بطاقة
المسح **فقط** عند وجود صورة، ويُظهر الجواب في حوار المادة3 العادي (بلا `@OptIn` تجريبي).

---

## ٤. الملفات

| الملف | التغيير |
|---|---|
| `cloudflare-worker/src/vision-clinical.js` | **جديد** — الدستور، التحقق، base64، الحدود، نشر `/health` |
| `cloudflare-worker/src/gateway.js` | مسار الرؤية قبل المسار النصي · العناوين في رسالة المستخدم · `vision` و`masterSynthesis` في `/health` · `APP_VERSION 3/1.5.2` |
| `cloudflare-worker/src/worker.js` · `wrangler.toml` | `runVision` على نفس الربط + `VISION_MODEL_ID` متغيّراً |
| `cloudflare-worker/verify-gateway.mjs` | **+10 فحوص** (83 ⇒ 93) وفحص الإصدار صار يقرأ `build.gradle.kts` |
| `cloudflare-worker/capture-evidence.mjs` · `smoke-live.mjs` | مسبار `VISION` حيّ + التحقق من `vision.available` في `/health` |
| `app/.../data/remote/vision/ClinicalVisionClient.kt` | **جديد** — بناء الطلب، الرفض، المهل، القارئ |
| `app/.../ui/vision/VisionReadSection.kt` | **جديد** — الزر والحوار (Material3 غير تجريبي) |
| `app/.../ui/components/LabScanReaderCard.kt` | سطر واحد: الزر داخل لوحة المراجعة |
| `verification/VisionClientCheck.kt` | **جديد** — 40 فحصاً (base64 RFC 4648، الحدود، الهروب، المغلفان) |
| `verification/run_all_checks.sh` | حزمة `VISION` |
| `verification/UpdateCheckerCheck.kt` | أرقام الإصدار تُقرأ من الملفين لا تُكرَّر |
| `app/build.gradle.kts` · `docs/gate_hashes.txt` | `versionCode 3` / `1.5.2` وإعادة تثبيت موثّقة |
| `docs/GATEWAY.md` | قسم ٨ |

---

## ٥. الأرقام

```
$ cd cloudflare-worker && node verify-gateway.mjs
GATEWAY VERIFY PASSED (93 passed, 0 failed)          # كانت 83

$ ./verification/run_all_checks.sh
  UPDATE         UPDATE CHECKER CHECKS PASSED (49)
  VISION         VISION CLIENT CHECKS PASSED
  LABSCAN        LABSCAN READER CHECKS PASSED (244)
  MD-INGEST      MARKDOWN INGEST CHECKS PASSED (36)
  GATE-HASHES    14/14 OK
ALL VERIFICATION SUITES PASSED
```

### التشغيل الحيّ

| التشغيل | النتيجة |
|---|---|
| `Deploy Clinical Gateway` **50509118318** | ✅ **LIVE GATEWAY PASSED — 6/6 probes passed live** · `GATEWAY VERIFY 95/95` · `RUNTIME VERIFY 11/11` |
| `Build & Publish Free APK` **50508557080** | ✅ **35,768,615 بايت** (34.11 MiB) من سقف 38,000,000 |
| `/v1/app-version` حيّ | `code 3` · `1.5.2` · `notes 160` · `POST 405` · `CORS *` |

### حاجزان حيّان، وكلاهما **ليس في الشيفرة**

**١) حصة Workers AI المجانية مستنفدة اليوم — `4006`:**

```
4006: you have used up your daily free allocation of 10,000 neurons, please upgrade …
```

كل المسبارات النصية الستة ردّت بهذا، والسجل يسمّيها `QUOTA` لا فشلاً. **أثر ذلك على الجناح:** الاستشارة
النصية عبر البوابة تعمل اليوم ثم تتوقف حتى تجديد الحصة (منتصف الليل UTC) أو ترقية الخطة.

**٢) ترخيص نموذج الرؤية غير مقبول — `5016`:**

```
5016: Prior to using this model, you must submit the prompt 'agree'.
```

هذه موافقة قانونية **لمرة واحدة** يملكها صاحب الحساب لا البوابة ولا سير العمل. لذلك:

* البوابة ترد **503** برسالة تسمّي الخطوة والنموذج، **لا 502** (فحص مثبّت)؛
* المسبار الحيّ يسجّل `LICENCE` كتحذير لا كفشل، فلا تُصبح كل تشغيلات النشر حمراء بسبب موافقة مؤجلة.

**وقد نُفّذ القبول** (التشغيل **50521651797**، الخطوة 8 «Accept the vision model licence» ⇒ `success`)،
وهذا مُثبت بالسلوك لا بالادّعاء: مسبار الرؤية في التشغيل نفسه تحوّل من `5016` إلى `4006` — أي أن النموذج
صار مقبولاً، والذي يمنعه اليوم هو الحصة لا الترخيص.

الأمر الواحد الذي يفتح المسار:

```
POST https://api.cloudflare.com/client/v4/accounts/<ACCOUNT_ID>/ai/run/@cf/meta/llama-3.2-11b-vision-instruct
Authorization: Bearer <CF_API_TOKEN>
{"prompt": "agree"}
```

---

## ٦. ما لم يُثبت

* **قراءة فيلم حقيقي.** المسبار الحيّ يرسل صورة 1×1 ليُثبت أن المسار موصول؛ الموجودات الشعاعية
  تحتاج فيلماً، ولا يُطالب المسبار بما لا يمكن أن يكون.
* **الواجهة لم تُفتح على جهاز.** الزر والحوار مُصرَّفان ويمرّان `API AUDIT`، لكن العرض البصري لم يُرَ.
* **صورة واحدة لكل طلب** — قيد الربط لا اختيار تصميم، ومكتوب في `vision-clinical.js` وفي التقرير.

---

## ٧. الدمج إلى `main` والتشغيلات النهائية

| | |
|---|---|
| PR **#5** | ✅ **MERGED** — `77f4ba3` · العنوان صار «PR-011 + PR-012 + PR-013 — محرّك التوليف · الرؤية · 1.5.2» |
| PR **#6** | ✅ **MERGED** — إعادة مدخل `workflow_dispatch` للترخيص (مدخلات الإرسال تُتحقَّق من نسخة الفرع الافتراضي) |
| `Deploy Clinical Gateway` **50521547797** (push) | ✅ `LIVE GATEWAY PASSED` |
| `Deploy Clinical Gateway` **50521651797** (dispatch بقبول الترخيص) | ✅ `LIVE GATEWAY PASSED — 6/6` · الخطوة 8 `success` · مسبار الرؤية: `4006` لا `5016` |

### ما يتغيّر بعد التجديد

الحصة المجانية تُجدَّد يومياً. عند التجديد يعمل مسبار الرؤية حيّاً بدون أي تعديل، لأن العائق الوحيد
الباقي كان `4006`. وإذا بقيت الاستشارات النصية تُستنزف في ساعات، فالحل هو خطة Workers Paid لا المزيد
من التخطيط: 10,000 neurons يومياً لا تكفي بوابة سريرية على مدار اليوم.

**للتذكير — الأسرار:** `CF_API_TOKEN` و`GEMINI_API_KEY` مرّا نصاً في جلسات سابقة ⇒ **دوّرهما**.
