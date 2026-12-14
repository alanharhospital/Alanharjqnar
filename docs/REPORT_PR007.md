# PR-007 — نطاق واحد فقط: `ai.alanharhospital.com` بلا بديل

**الفرع:** `arena/245b17ac-alanharjqnar` · **التاريخ:** 2026-12-13
**الحزمة:** `CLOUDFLARE` صارت تُثبت النطاق، والمفاتيح الأربعة عشر لم تُلمس (`GATE-HASHES 14/14`)

---

## ١. جرد المسارات — قبل وبعد

| المسار | قبل | بعد | مكانه |
|---|---|---|---|
| نقطة الأساس (POST للبوابة) | `…ammaralqhwi20.workers.dev/` | **`https://ai.alanharhospital.com/`** | `CloudflareWorkersAiProvider.DEFAULT_ENDPOINT` |
| فحص الصحة | `…workers.dev/health` | **`https://ai.alanharhospital.com/health`** | `HEALTH_ENDPOINT` (ثابت جديد) |
| إكمال المحادثة (شكل OpenAI) | `…workers.dev/` | **`https://ai.alanharhospital.com/v1/chat/completions`** | `AiProviderId.CLOUDFLARE.baseUrl = "…/v1"` → `${baseUrl}/chat/completions` |
| الصومات الرباعية | `https://ai.alanharhospital.com/capsules/` | بلا تغيير (كان صحيحاً) | `CapsuleEndpoint.OFFICIAL_BASE` (PR-006) |

`AiRoutingGateway.kt` **لا يحوي أي عنوان URL** — فُحص: التوجيه يمرّ عبر مزوّدين، والعنوان يعيش في
`CloudflareWorkersAiProvider` و`AiProviderModels` وحدهما. لا شيء فيه يحتاج تعديلاً.

---

## ٢. لماذا حُذف البديل، لا لماذا حُذف العنوان فقط

العنوان القديم كان يُبرَّر بجملة واحدة: «احتياطي حتى يُطبَّق استثناء WAF». وهذه الجملة هي المشكلة
نفسها — ما دام يوجد مضيف ثانٍ غير محجوب، فإن تحدّي Cloudflare على النطاق الرسمي **لا يظهر لأحد**:
التطبيق يجيب من المضيف الآخر، وكل مسبار يبدو أخضر، ويبقى المستخدم يظنّ أن النطاق الرسمي يعمل.

مع نطاق واحد تصبح النتيجة واحدة من اثنتين، وكلتاهما صادقة: يعمل، أو يفشل برسالة تُشير إلى WAF.

**الثمن المعلوم:** إن لم يكن استثناء `/health` و`/v1/` و`/capsules/` مطبَّقاً في حساب Cloudflare،
فسيفشل المساعد على الأجهزة الحقيقية بـ`403`. لذلك قبل بناء APK للتوزيع:

```bash
node cloudflare/waf-exception.mjs --apply     # يضيف /capsules/ أيضاً (PR-006)
node cloudflare/waf-exception.mjs --verify    # يجب أن يعيد 200 من /health
```

وإن نجح، اضبط `WAF_DOMAIN_EXEMPT=true` ليصير مسبار النطاق في CI قاتلاً بدل متسامح.

---

## ٣. ما لم يُغيَّر، ولماذا

`cloudflare-worker/smoke-live.mjs` و`verify-gateway.mjs` و`capture-evidence.mjs` و`.github/workflows/deploy_worker*.yml`
ما زالت تذكر المضيف القديم — وهذا **صحيح**: تلك أدوات تنشر الـWorker وتختبره من عنوانه المباشر،
وهو الشيء الذي يجب أن تختبره. ليست مساراً في التطبيق، ولا بديلاً يلجأ إليه المستخدم.

فُحص أيضاً: `GeminiScientificAssistant.kt` (ملف محمي) كان يشير إلى الثابت
`CLOUDFLARE_GATEWAY_URL = CloudflareWorkersAiProvider.DEFAULT_ENDPOINT` — **إشارة لا نسخة**، فتغيّر
العنوان معه بلا لمس الملف. ولهذا بقيت الهاشات الأربعة عشر مطابقة.

---

## ٤. كيف يُثبَت ذلك الآن، لا كيف يُوعَد

في `verification/CloudflareGatewayCheck.kt` (تُنفَّذ في كل بناء):

```
cf.endpoint.official              DEFAULT_ENDPOINT == "https://ai.alanharhospital.com/"
cf.domain.constant                OFFICIAL_DOMAIN == النطاق
cf.health.url                     HEALTH_ENDPOINT == "…/health"
cf.health.composed.from.endpoint  DEFAULT_ENDPOINT + "health" == HEALTH_ENDPOINT
cf.chat.url                       CHAT_COMPLETIONS_ENDPOINT == "…/v1/chat/completions"
cf.chat.composed.from.provider.base   "${CLOUDFLARE.baseUrl}/chat/completions" == ذلك العنوان بالضبط
cf.capsules.prefix / .agrees.with.reader / .malaria.url
cf.audit.no.legacy.host.in.code   لا نصّ "workers.dev" داخل أي literal في app/src/main/java
cf.audit.no.legacy.url.literal    صفر عناوين قديمة كنصّ
cf.audit.stub.mirrors.production  المرآة في الحزمة لا تذكر المضيف القديم
cf.audit.preflight.official       worker_preflight.sh يفحص النطاق الرسمي افتراضياً
```

الفحص يمرّ على **كل** ملفات `app/src/main/java` (أكثر من 100 ملف) ويسقط إن ظهر المضيف القديم داخل
نصّ برمجي مرة أخرى. التعليقات مستثناة عمداً: سبب الحذف يجب أن يبقى مكتوباً بجوار المكان.

---

## ٥. ما يحتاجه هذا التغيير منك

1. **`waf-exception.mjs --apply`** (لأن القاعدة وُسِّعت بـ`/capsules/`)، ثم `--verify`.
2. بناء APK: `workflow_dispatch` على هذا الفرع (أو دمج ثم البناء على `main`).
3. أول تشغيل على جهاز: شارة المساعد يجب أن تتحوّل إلى خضراء عبر `/health` الرسمي. إن بقيت حمراء
   فالقاعدة لم تُطبَّق بعد، والرسالة ستحمل رمز 403 من Cloudflare لا خطأ شبكة.

---

## ٦. سجل البناء الفعلي — 2026-12-13، التشغيل `49183298110`

شُغِّل خط البناء على هذا الفرع (`workflow_dispatch`، لأن `main.yml` يستجيب للدفع على `main` فقط
وللنداء اليدوي). النتائج كما هي، بلا تجميل:

| الوظيفة | النتيجة | الدليل |
|---|---|---|
| **Build Al-Anhar Journal APK** | ✅ نجحت | ترجمت كل ملفات Compose الجديدة (قارئ الفحوصات، وصومعة المساعد، ودعم الكاش) لأول مرة بمترجم Android الحقيقي |
| حجم الـAPK | **35,821,323 بايت** | الـartifact `Al-Anhar-Journal-APK`؛ `apk_size_gate.sh` مرّ ⇒ تحت السقف 38,000,000 بفسحة ~2.18 MB. الزيادة عن 35,381,710 السابق: **+439,613 بايت (1.24%)** |
| **Probe ai.alanharhospital.com** | ❌ فشل | `HTTP 403 · "Just a moment..." · server: cloudflare` — النطاق **ما زال محجوباً** |

التشغيل كلّه انتهى `success` رغم فشل وظيفة المسبار، وهذا **بالتصميم**: المسبار متسامح ما دام
`WAF_DOMAIN_EXEMPT` غير مضبوط على `true`. لكن الرسالة صريحة ولا تُخفى.

### المعنى المباشر لهذه النتيجة

التطبيق الآن **بلا مضيف بديل**: على جهاز حقيقي، المساعد سيفشل بـ`403` حتى تُطبَّق قاعدة التخطّي.
هذا هو الأثر الذي حذّر منه §٢، وقد أثبته CI بالأرقام بدل أن يبقى احتمالاً:

```
node cloudflare/waf-exception.mjs --apply
node cloudflare/waf-exception.mjs --verify       # المطلوب: GET /health → 200
```

ثم `WAF_DOMAIN_EXEMPT=true` في متغيّرات المستودع ليصير المسبار قاتلاً، وأعد تشغيل البناء: يجب أن
يتحوّل صفّ المسبار إلى ✅، وعندها فقط يكون حذف البديل قراراً آمناً لا مقامرة.

---

## ٧. تنفيذ الاستثناء — ثلاث طرق، اختر أسرعها

لا يمكن تنفيذ الكتابة من بيئة الوكيل: لا يوجد توكن Cloudflare فيها، **والشبكة محجوبة عن
`api.cloudflare.com`** (`SSL_ERROR_SYSCALL`). هذا قيد بيئة، لا خطوة منسيّة. الطرق الثلاث أدناه تعمل
من مكان تملك فيه الصلاحية.

### أ. اللوحة — بلا توكن، دقيقة واحدة

`dash.cloudflare.com` → نطاق **alanharhospital.com** → **Security → WAF → Custom rules → Create rule**

- **Name:** `PR-004: exempt the clinical gateway API`
- **Expression (Field = Custom filter expression):**

```
(http.host eq "ai.alanharhospital.com" and (http.request.uri.path eq "/health" or starts_with(http.request.uri.path, "/v1/") or starts_with(http.request.uri.path, "/capsules/")))
```

- **Action:** `Skip` → اختر: `All remaining custom rules` **و** `WAF Managed Rules` **و**
  `Bot Fight Mode` **و** `Security Level` **و** `Rate limiting`.
  *(تخطّي واحد فقط من هذه هو سبب النتيجة الشهيرة: «نجح السكربت والنطاق ما زال 403».)*
- **Deploy** → ثم `curl -s https://ai.alanharhospital.com/health` من جهازك: يجب أن يعود JSON فيه
  `"available"`، لا صفحة «Just a moment...».

### ب. سكربت من جهازك — يكتب ويعيد الفحص في خطوة واحدة

```bash
export CLOUDFLARE_API_TOKEN=...        # Zone:Firewall Services:Edit + Zone:Zone:Read
node cloudflare/waf-exception.mjs --apply --verify
```

يطبع الآن مسبارين حقيقيين: `GET /health`، و**`POST /v1/chat/completions`** بنفس جسم التطبيق
(`{"prompt":…}`) — وهو الصفّ الذي يسمّيه معيار PR-003 («403 → 200 مع 2.4»).

### ج. GitHub Actions — التوكن يبقى سرّاً في المستودع

`Settings → Secrets → Actions` → أضف `CLOUDFLARE_WAF_TOKEN` (بصلاحية WAF للـzone فقط) →
Actions → **Cloudflare WAF exception** → `mode: apply` → بعد النجاح `mode: verify`.

### ثم الخطوة الأخيرة: المتغيّر

`Settings → Secrets and variables → Actions → Variables` → **New repository variable**:

```
WAF_DOMAIN_EXEMPT = true
```

**لا تُضبط قبل نجاح `--verify`.** ضبطها الآن يجعل `probe-official-domain` قاتلاً والنطاق ما زال
يردّ 403، أي أن كل بناء يصير أحمر بلا سبب في الكود — وهو عكس ما وُضع المتغيّر لأجله.

---

## ٨. نتيجة `--verify` الفعلية بعد نشر الاستثناء (2026-12-13)

شُغِّل الفحص من شبكة تصل النطاق (GitHub Actions، لأن بيئة العمل هنا لا تخرج إلى
`ai.alanharhospital.com`). التشغيلان: `49188472093` ثم `49188543875` (بعد إضافة الإبلاغ
عبر annotations). النتيجة الحقيقية لكل هدف:

| # | الطلب | الحالة | المعنى |
|---|---|---|---|
| ١ | `GET /health` | **200** ✅ | `{"status":"ok","available":true,…}` — **الاستثناء يعمل، لا تحدّي ولا 403** |
| ٢ | `GET /v1/chat/completions` | 404 | المسار يصل إلى الـWorker، لكن الـWorker لا يعرّفه (وهذا متوقَّع لهذا الطلب تحديداً) |
| ٣ | `GET /capsules/malaria` | 404 | يصل، والمسار غير منفَّذ في الـWorker المنشور |
| ٤ | `POST /v1/chat/completions` | **405** ❌ | `{"response":"الطريقة POST غير مدعومة على /v1/chat/completions. استخدم GET للواجهة أو POST للاستشارة."}` |

**الخلاصة في سطر:** عائق WAF **انتهى** — كل مسار يصل الآن إلى الـWorker بلا تحدٍّ. والمتبقّي
عائق مختلف تماماً: **عقد الـWorker المنشور لا يعرف `/v1/chat/completions` ولا `/capsules/{key}`**.

### أين الـ405 من؟

ليس من Cloudflare. من `cloudflare-worker/src/gateway.js:1846` — وهو الكود المنشور نفسه:
المسارات المدعومة هي `POST /` و`POST /api` و`POST /ask` (و`GET /health`)، وأي `POST` على مسار
آخر يسقط في `errorResponse(405, …)`. أي أن رسالة الـ405 هي رسالة مستودعنا.

### ما يعنيه ذلك للتطبيق

`CloudflareWorkersAiProvider` يشير إلى `/v1/chat/completions` (POST) و`/capsules/{key}`، وكلاهما
غير موجود على الـWorker المنشور ⇒ المحادثة والكبسولات ستفشل من التطبيق الحقيقي رغم أن الشبكة
سليمة. هذا لا يُصلَح بضبط WAF، ويحتاج قراراً: إمّا أن يتعلّم الـWorker المسارين (فتصير
الواجهة متوافقة مع OpenAI ويُخدَم `/capsules/` من KV)، أو أن يتعلّم التطبيق عقد الـWorker
الحالي (`POST /ask`). سجلّ التحقق هذا لا يحسم أيهما — القرار لك.

### ملاحظة أمانة

§٦ أعلاه سجّل صفّ المسبار ❌ (403) وهو ما كان صحيحاً في تشغيل `49183298110`. هذا القسم يحلّ
محلّه: الاعتراض زال، والـ405 ليس استثناءً من التصريح بل نقص في عقد الـWorker.
