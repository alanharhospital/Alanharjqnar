# تحقيق جنائي: مفاتيح Groq وGemini ومسار الاستدعاء وأسباب الفشل

**التاريخ:** 2026-12-13 · **الفرع:** `arena/133d409d-alanharjqnar` · **النطاق:** تطبيق الأندرويد + بوابة Cloudflare
**الحالة:** PR #8 مدموج في `main` (`75b101f`) · **لم يُعدَّل أي كود في هذا التحقيق** · بصمات البوابة 14/14 كما هي.

> **قاعدة التعامل مع الأسرار في هذا المستند:** لا يظهر أي مفتاح بقيمته، ولا حتى جزئياً. ما يظهر هو: **أين** يعيش المفتاح، و**كيف** يصل إلى الجهاز، و**هل** هو داخل الـAPK، و**ما شكل القيمة** (طول/بادئة) فقط.

---

## ٠. الخلاصة في جدول واحد

| السؤال | الجواب المختصر | الدليل |
|---|---|---|
| هل مفتاح **Groq** مكتوب داخل APK؟ | **نعم — عمداً، وقت البناء فقط** | `main.yml:94-106` → `BuildInjectedKeys.kt:19` |
| هل هو موجود في المستودع؟ | **لا.** القيمة في الشجرة نص فارغ، والسجل يحوي بدائل اختبار فقط | `BuildInjectedKeys.kt:19` · scan على `gsk_` في كل التاريخ |
| هل مفتاح **Gemini** داخل APK؟ | **لا** عبر REST (نص فارغ، والمزوّد غير موصول). Gemini يعمل عبر Firebase AI بهوية التطبيق لا بمفتاح | `HospitalCredentials.kt:34` · `FirebaseGeminiProvider.kt:11-16` |
| هل يمرّ أي منهما عبر `ai.alanharhospital.com`؟ | **لا.** الاثنان يُنادَوان **مباشرة من الهاتف**؛ الـWorker لا يعرف Groq ولا Gemini إطلاقاً | `AiProviderModels.kt:23` · `GroqChatProvider.kt:23` · `grep` على Worker = صفر |
| هل المفاتيح فعّالة الآن؟ | **لا يمكن إثباته من هذه البيئة** (لا شبكة إلى `api.groq.com` / Google). لا يوجد أي مسبار حيّ لهما في CI | القسم ٣ |
| هل «حجب اليمن» سبب فشل Gemini؟ | **لا — فرضية مدحوضة.** اليمن مدرج رسمياً في قائمة المناطق المدعومة لدى Google | القسم ٤.١ |
| هل كان سقف 8,000 ms هو سبب فشل Groq؟ | **نعم، وهذا مُثبت بالكود**: السقف كان أصغر من مجموع مهلة النقل (7s + 12s) ومن زمن توليد 900 توكن | القسم ٤.٢ |
| هل يصلح نقل الاستدعاء إلى الـWorker؟ | **نعم، وهو المسار الصحيح** — والريبو يبرهن النمط أصلاً: Gemini يُنادى من GitHub Actions بنجاح | القسم ٥ |

---

## ١. جرد المفاتيح (Key Inventory)

### ١.١ مفتاح Groq

| البند | التفصيل |
|---|---|
| **المصدر الوحيد** | GitHub Secret باسم `GROQ_API_KEY` (`.github/workflows/main.yml:96`) |
| **طريقة الحقن** | خطوة `Inject build-time AI key` (`main.yml:94`) تكتب القيمة داخل `BuildInjectedKeys.GROQ_API_KEY` قبل الترجمة (`main.yml:103`) ثم تُعيد الملف إلى حالته الفارغة |
| **هل يُشحن داخل APK؟** | **نعم.** الثابت Kotlin يُترجَم إلى DEX (وقد يُضمَّن inline). أي `strings` أو `jadx` على الـAPK يستخرجه |
| **دليل التنفيذ الفعلي** | تشغيل APK `50533358828` نشر التعليق: **`AI provisioning::GROQ_API_KEY injected from secrets.`** |
| **في المستودع** | `const val GROQ_API_KEY: String = ""` (`BuildInjectedKeys.kt:19`) — وفارغ أيضاً في `HospitalCredentials.kt:37` |
| **في سجل Git** | لا يوجد أي مفتاح `gsk_` حقيقي (الطول ≥ 40) في أي commit. كل ما وُجد بادئات اختبار: `gsk_default…`، `gsk_test…`، `gsk_valid…`، `gsk_synth…` |
| **حاجز الحماية** | `DualCascadeCheck.kt:30` يفشل إن كان الثابت غير فارغ في الشجرة، و`main.yml:275` يتحقق أن الخطوة أعادت الملف إلى نص فارغ |
| **مسار بديل وقت التشغيل** | `AiKeyVault` (AndroidKeyStore + AES-256-GCM) يسمح لمدير النظام بإدخال مفتاح من شاشة الإعدادات (`AlQahwiAssistantSection.kt:711`, tag `groq_key_field`) — يتقدّم على المفتاح المدمج |
| **ترتيب الأولوية في الكود** | مدمج → `<meta-data com.example.alanhar.groq_api_key>` → خاصية بناء `-Palanhar.groq.key` → لا شيء (`HospitalDefaultKeys.kt:40-58`) |

**الخلاصة الأمنية:** المفتاح **ليس** في Git، لكنه **داخل كل نسخة APK** منشورة على GitHub Releases. أي شخص يحمّل الـAPK (35,770,531 بايت) يستطيع استخراجه. هذا يعني عملياً: كل الأطباء يتشاركون **مفتاحاً واحداً وحصة Groq واحدة**.

### ١.٢ مفتاح Gemini

| البند | التفصيل |
|---|---|
| **في التطبيق (REST)** | `HospitalCredentials.GEMINI_API_KEY = ""` (`HospitalCredentials.kt:34`) — **لا يوجد حقن بناء** لأي مسار يخصّ Gemini |
| **مزوّد REST** | `GeminiRestChatProvider` يقرأ المفتاح من `keyProvider` ويضعه في ترويسة `X-goog-api-key` (`GeminiRestChatProvider.kt:44`)، ونقطة النهاية `https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent` (`:119-120`) |
| **هل هو موصول فعلاً؟** | **لا.** لا يوجد أي `GeminiRestChatProvider(...)` في شجرة الإنتاج — يُستنسخ في فحص العقد فقط (`verification/DualCascadeCheck.kt:37`) بمفتاح وهمي |
| **المسار الفعلي** | **Firebase AI Logic** (`FirebaseGeminiProvider.kt` + `GeminiScientificAssistant.kt:41`): النموذج `gemini-3.8-flash`، والهوية هي **التطبيق نفسه** (google-services.json + App Check)، بلا مفتاح Gemini في العميل |
| **في GitHub Actions** | `GEMINI_API_KEY` موجود كسرّ ويُستخدم **على الخادم** في `clinical_cron_bot.yml:95,122` لتوليد كبسولات WHO |
| **تاريخياً** | تعليق `HospitalCredentials.kt:13-25` يوثّق أن القيمة كانت مملوءة وقت التطوير، و**رفض GitHub push protection** دفعها لأنها مفتاح حساب خدمة GCP حيّ. لم تُودَع أبداً. وفحص السجل الآن: **لا يوجد أي `BEGIN PRIVATE KEY`** في أي commit |

### ١.٣ مفاتيح أخرى ظاهرة (ليست أسراراً لكنها تستحق الضبط)

| المفتاح | الموقع | الطبيعة |
|---|---|---|
| Firebase API key (يبدأ `AIza…`، طوله 39) | `app/google-services.json` (كتلتا `client`) + نسخ في `public/assets/aistudio/*.json` | **مُعرِّف عام** بتصميم Firebase، لكن يجب تقييده في Google Cloud بحيث لا يسمح بـ`generativelanguage.googleapis.com` |
| مفاتيح Cloudflare | لا شيء في الشجرة | `CF_API_TOKEN` سرّ GitHub يُستخدم للنشر فقط (`deploy-worker.yml`) |
| الـWorker نفسه | `wrangler.toml` | **صفر أسرار**: `[ai] binding = "AI"` + `MODEL_ID` + `VISION_MODEL_ID` + `TIMEOUT_MS` فقط. تعليق الملف ينصّ: «No KV, no D1, no secrets» — ولا يوجد أي `env.GROQ_API_KEY` أو `env.GEMINI_API_KEY` |

---

## ٢. مسار الاستدعاء (Call Flow)

### ٢.١ المساعد السريري (Bedside Assistant)

```
┌─ الهاتف (شبكة يمن موبايل / YemenNet / TeleYemen) ─────────────────────────┐
│                                                                          │
│  ClinicalIntelligenceScreen                                              │
│        │                                                                 │
│        ▼                                                                 │
│  HospitalAssistantGateway  (AiRoutingGateway.kt:351)                     │
│        │  ceilingFor(): CLOUDFLARE→20s · غيرها→15s  (:527, :727, :736)   │
│        ▼                                                                 │
│  AssistantProviderChain.networkProviders  (AssistantProviderChain.kt:45) │
│        ├── ① CloudflareWorkersAiProvider                                 │
│        │      POST https://ai.alanharhospital.com/v1/chat/completions    │
│        │      (CloudflareWorkersAiProvider.kt:265)                       │
│        │      connect 10s / read 40s  (:315, :324)                       │
│        │      ORIGIN_SAFE_ENDPOINT = null  (:286) → لا مضيف بديل        │
│        │                                                                 │
│        ├── ② GroqChatProvider   (AssistantProviderChain.kt:54)           │
│        │      POST https://api.groq.com/openai/v1/chat/completions       │
│        │      (GroqChatProvider.kt:23 + AiProviderModels.kt:23)          │
│        │      HttpURLConnection مباشرة من الجهاز  (:40)                  │
│        │      Authorization: Bearer <المفتاح المدمج>  (:46)              │
│        │      connect 7s / read 12s (HospitalCredentials.kt:42-43)       │
│        │      model llama-3.3-70b-versatile, max_tokens 900 (:76-77,:108)│
│        │                                                                 │
│        └── ③ OFFLINE_VAULTS (لا شبكة)                                    │
└──────────────────────────────────────────────────────────────────────────┘
```

**نقطة حاسمة:** في المساعد، **Gemini ليس في السلسلة إطلاقاً** (`AssistantProviderChain.kt:45-59`). أُزيل بعد أن ثبت فشله الميداني، وصار الأساسي هو بوابة المستشفى.

### ٢.٢ محلّل الحالات (Case Analyzer)

```
AiCaseFailoverOrchestrator (MainActivity.kt:224-233)
   providers = { GEMINI, GROQ, OPENROUTER }        ← لاحظ: لا CLOUDFLARE هنا
        │
        ▼
AiCaseTierPlan.build (AiCaseTierPlan.kt:178-226)
   DEFAULT_ORDER = [ CLOUDFLARE, GEMINI, GROQ, OPENROUTER ]  (:171-176)
   CLOUDFLARE مُقدَّم دائماً (:27) لكنه **غير قابل للبناء** لأنه غير مسجَّل
   ⇒ يُسقَط في مرحلة constructible  ⇒ الخطة الفعلية تبدأ بـ GEMINI
        │
        ├── GEMINI  → GeminiScientificAssistant (Firebase AI SDK)
        │             model gemini-3.8-flash (:41) · timeout 18s
        │             لا مفتاح؛ App Check يوقّع الطلب
        │
        ├── GROQ    → OpenAiCompatibleAiProvider.analyzeCase
        │             POST ${baseUrl}/chat/completions (:109)
        │             baseUrl = https://api.groq.com/openai/v1
        │
        └── OPENROUTER → https://openrouter.ai/api/v1  (+ ترويسة Referer = alanhar-hospital.org، :892)
   
الميزانيات (AiCaseTierPlan.Budget):
   TRANSPORT_READ_TIMEOUT_MS = 20,000  (:49)
   TIER_TIMEOUT_MS           = 25,000  (:63)
   CLOUDFLARE_TIER_TIMEOUT_MS= 40,000  (:69)
   TOTAL_CEILING_MS          = 230,000 نظرياً (:84)
   فشل شبكة قاتل (DNS/رفض اتصال) يُنهي الشلال فوراً  (isFatalNetworkFailure، :97)
```

### ٢.٣ المساعد المضمّن في البطاقات (Inline AI)

`ClinicalInlineAiService`: مرحلة `GEMINI` (Firebase AI، بشرط `FirebaseApp` مهيّأ، `:249-253`) ← ثم `GROQ` (`:193-200`، النموذج `llama-3.3-70b-versatile`، `:323`) ← ثم `OPENROUTER`، وكلها داخل سقف كلي واحد.

### ٢.٤ البوابة (Worker)

```
POST https://ai.alanharhospital.com/v1/chat/completions
        │
        ▼
   handleAsk (gateway.js)  →  env.AI.run(الـ70B fp8, {max_tokens:2048, temperature:0.25, top_p:0.9})
        │                        (gateway.js:92 · MODEL_ID:64 · MODEL_FALLBACKS:77)
        ▼
   ميزانية الخادم: DEFAULT_TIMEOUT_MS = 38,000 (gateway.js:139)
```

**لا يوجد أي نداء خارجي غير Workers AI.** الـWorker لا يعرف Groq ولا Gemini — لا متغيّر بيئة ولا شيفرة. أي «نقل إلى الخادم» يحتاج **بناءه**، لا تفعيله.

---

## ٣. هل المفاتيح فعّالة الآن؟ (ما يمكن إثباته وما لا يمكن)

| السؤال | الجواب |
|---|---|
| هل يمكن التحقق من صلاحية مفتاح Groq من هذه البيئة؟ | **لا.** الخروج الشبكي محصور في مضيفات البناء؛ `api.groq.com` غير قابل للوصول من هنا |
| هل يوجد مسبار حيّ للمفتاحين في CI؟ | **لا.** `smoke-live.mjs` و`capture-evidence.mjs` يختبران البوابة (Workers AI) فقط. `clinical_cron_bot.yml` هو الوحيد الذي يستخدم `GEMINI_API_KEY` حقيقةً (على الخادم) |
| إذن كيف نعرف الحالة؟ | بالاستدلال من السلوك المسجَّل، لا بالادعاء: مفتاح مرفوض يعطي `Groq HTTP 401`، وحصة مستنفدة تعطي `Groq HTTP 429`، وسقف عميل يعطي `GROQ: no response within …ms` (`GroqChatProvider.kt:56` مقابل `AiRoutingGateway.kt:501`) |
| ماذا كانت الرسالة الميدانية فعلاً؟ | **`GROQ: no response within 8000ms`** — أي قطع بمهلة العميل، لا رفض من Groq (موثّق في `docs/AUDIT_AI_PIPELINE.md:13`) |

**توصية قياس (لا تنفيذ في هذا التحقيق):** إضافة مسبار واحد في `capture-evidence.mjs` يسأل البوابة عن مزوّديها وحالة مفاتيحها (`/health` يعرض `providers`)، ثم مسبار Groq مباشر من الـrunner. بدونه، «المفتاح فعّال» سيبقى افتراضاً.

---

## ٤. تحليل الأسباب الجذرية

### ٤.١ Gemini — ثلاثة أسباب، وواحد منها **ليس** ما ظُنّ

**أ) App Check هو الفشل الحقيقي (مؤكَّد من المستودع).**
مسار Firebase AI يرفق رمز App Check في كل طلب. على نسخة موقّعة بمفتاح debug، يُولَّد رمز **لكل جهاز**، ويرفضه الـbackend. شهادة المستودع في `docs/FIREBASE_GEMINI_FAILOVER_AUDIT.md:140`:

> «Gemini fails at `FirebaseGeminiProvider.kt:134` with `ServerException` … The App Check token *was* attached — as `{"error":"UNKNOWN_ERROR"}` … Client-side token generation is the origin; the visible failure is a server rejection.»

والكود الحالي يصنّف هذا صراحةً: `FirebaseAiFailure.APP_CHECK_REJECTED` و`APP_CHECK_TOKEN_UNAVAILABLE` (`FirebaseGeminiProvider.kt:57-107`). وفي التطبيق: `403` مصحوبة بـ`app|token|integrity` ← `ErrorCategory.APP_CHECK` (`ClinicalErrorMapper.kt:48`)، والمستخدم يرى «تعذر التحقق الأمني من التطبيق (App Check)».

**ب) مسار REST بلا مفتاح (مؤكَّد).** `HospitalCredentials.kt:34` فارغ، و`GeminiRestChatProvider.kt:30-34` يُرجع فوراً `Gemini: no key available.` — لكن هذا المزوّد **غير موصول** أصلاً.

**ج) فرضية «حجب Google لليمن عبر IP» — مدحوضة بالدليل الرسمي.**
صفحة Google الرسمية «Available regions for Google AI Studio and Gemini API» تسرد **اليمن** ضمن الدول والمناطق المدعومة (تحقّقت من الصفحة في 2026-12-13). وعليه:

- لا يوجد أساس لتفسير الفشل بـ`403` جغرافي.
- لو ظهر `403` فعلاً، فالأرجح أنه App Check أو تقييد مفتاح/حصة، لا الموقع الجغرافي.
- ومع ذلك: **القيود المفروضة على مفتاح Firebase** قد تمنع `generativelanguage.googleapis.com` صراحةً، وهذا ما تنصح Google به فعلاً (تقييد المفتاح على `firebasevertexai.googleapis.com` و`firebaseappcheck.googleapis.com` فقط).

**د) ماذا عن أخطاء TLS/DNS على شبكات يمنية؟**
هذه تُصنَّف في الكود كـ`NETWORK` (`UnknownHostException`/`SocketTimeoutException`/`ConnectException`، `ClinicalErrorMapper.kt:102-108`) ولها نص مختلف تماماً. لم تُسجَّل كسبب Gemini في المستودع؛ ولا يمكنني اختبار شبكات يمن موبايل من هنا، ولن أدّعي ذلك.

### ٤.٢ Groq — سقف 8 ثوانٍ تحت النقل، وليس عطلاً عند Groq

**المعادلة التي كانت مكسورة:**

```
ميزانية المحاولة (السقف)  = 8,000 ms
مهلة النقل الفعلية        = connect 7,000 + read 12,000 = 19,000 ms
توليد 900 توكن على 70B     ≈ 2,000 – 10,000 ms
⇒ السقف يقطع الطلب قبل أن يملك المقبس فرصته الكاملة
```

- الرقم 8,000 كان **ميزانية عميل لكل مزوّد**، لا مهلة Worker (38,000 في `gateway.js:139`) ولا مهلة نقل.
- الرسالة `GROQ: no response within 8000ms` تُبنى فقط عندما `error == null` (`AiRoutingGateway.kt:501`) — أي **إلغاء coroutine**، لا استجابة من Groq.
- لو كان الرفض من Groq لظهر: `Groq HTTP 401` (مفتاح) أو `Groq HTTP 429` (حصة) (`GroqChatProvider.kt:56`).

**الإصلاح المطبَّق (PR-014):**

| الثابت | القيمة | السطر |
|---|---|---|
| `PRIMARY_TIER_CEILING_MS` (Cloudflare) | 20,000 | `AiRoutingGateway.kt:727` |
| `FALLBACK_TIER_CEILING_MS` (Groq) | 15,000 | `AiRoutingGateway.kt:736` |
| المجموع | 35,000 < وعد الشاشة 40,000 < مهلة Worker 38,000 | `verification/AssistantScreenContractCheck.kt:126-133` |

**هل كانت هناك 429 من Groq؟** ممكنة نظرياً، لأن كل الأجهزة تتشارك **مفتاحاً واحداً** مضمَّناً في الـAPK. لكنها **ليست** التشخيص المسجَّل. وعند حدوثها: `retryAfterSeconds` يُحترم، وإلا 60 ثانية تهدئة (`AiCaseFailoverOrchestrator.kt:383-384, 484`)، ثم يُستأنف الشلال.

**فارق إضافي مهم:** الـAPK يحمل مفتاحاً واحداً للجميع ⇒ الحصة اليومية لـGroq تُستهلك بمجموع الأطباء، وأول من يستهلكها يرى 429 بينما الآخرون يظنون أن الشبكة تعطّلت.

### ٤.٣ خلل معماري ثانٍ وجد أثناء التحقيق (لم يكن في السؤال)

`AiCaseTierPlan` يعلن أن Cloudflare «يتقدّم كل خطة» (`AiCaseTierPlan.kt:27`)، لكن `MainActivity.kt:226-230` **لا يسجّل** مزوّداً لـ`CLOUDFLARE` في محلّل الحالات.

> **تصحيح (PR-016):** حين حاولنا إصلاح هذا السطر تبيّن أن الاستنتاج التالي **مبالغ فيه**. `AiCaseFailoverOrchestrator.resolveProvider` (س346-353) يبني `CloudflareWorkersAiCaseProvider` عند الطلب لأي مزوّد **بلا مفتاح** لم تُسجّله الخريطة، وCLOUDFLARE مُهيّأ افتراضياً (`ApiKeyVault.kt:357`). أي أن المحلّل **كان** يبدأ من البوابة فعلاً؛ العيب الحقيقي أصغر: الخريطة لا تقول الحقيقة عن نفسها، وكل استدعاء كان يخصّص نسخة جديدة بدل النسخة المشتركة. أُصلح التسجيل في PR-016، وأُضيف فحص يقرأ `MainActivity` و`AiCaseTierPlan` معاً، لكن **الجملة أدناه لم تكن صحيحة** ويُحفظ أثر التصحيح بدل حذفه.

النص الأصلي (مُبالَغ فيه): النتيجة: المحلّل — وهو أهم شاشة سريرية — يبدأ من Firebase AI (المفشول ميدانياً) ثم Groq، بينما المساعد السريع يبدأ من البوابة السليمة. هذا يفسّر لماذا «المحلل يفشل والمساعد يعمل».

---

## ٥. هل يعمل نقل الاستدعاء إلى الـWorker؟ وكيف؟

### ٥.١ الحكم: نعم، وهو التصميم الصحيح — والمستودع يبرهن النمط

- **Gemini على الخادم يعمل فعلاً اليوم** في هذا المستودع: `scripts/autonomous_capsules_sync.py:94-96` ينادي `generativelanguage.googleapis.com/v1beta/models/{model}:generateContent` بمفتاح من سرّ GitHub، ويُشغَّل من `.github/workflows/clinical_cron_bot.yml:95`. أي أن الاستدعاء من مركز بيانات (لا من هاتف يمني) ناجح ومُجرَّب.
- **Groq** ليس إلا `POST /openai/v1/chat/completions` بترويسة `Authorization: Bearer` — لا شيء يمنع الـWorker من تنفيذه.
- **الـWorker لا يعرف أياً منهما الآن.** هذا قرار، لا سهو: `wrangler.toml` ينصّ «No KV, no D1, no DOCTYPE… no secrets».

### ٥.٢ لماذا يصلح النقل — وما الذي **لا** يصلحه

| ما يصلحه فعلاً | السبب التقني |
|---|---|
| **إخراج المفتاح من الـAPK** | لا شيء قابل للاستخراج من 35 MB؛ الدوران لا يحتاج إعادة بناء |
| **الحصة** | مفتاح واحد على الخادم + خادم واحد يوزّع، بدل N جهازاً يستهلك نفس الحصة بلا تنسيق |
| **App Check** | لا وجود له في مسار API key من الخادم ⇒ يزول سبب فشل Gemini الحقيقي |
| **زمن الـ4G** | handshake واحد إلى بوابة المستشفى (مضيف واحد، اتصال يُعاد استعماله) بدل مصافحة TLS لكل مزوّد خارجي من الراديو |
| **مهلة واحدة مفهومة** | الـ38 ثانية تصبح سقفاً حقيقياً لكل شيء تحت البوابة |

| ما **لا** يصلحه | التوضيح |
|---|---|
| «حجب جغرافي لليمن» | لم يكن قائماً أصلاً (اليمن مدعومة) — لا تتوقّع معجزة من نقله |
| حدود Google نفسها | مفاتيح Firebase المقيّدة، أو حصة المشروع، أو إساءة الاستخدام — تبقى على الخادم أيضاً |
| الكلفة | Groq/Gemini مجانيان بحدودهما؛ الـWorker المجاني يتحمّل الطلبات، لكن **زمن الجدار** يبقى مقيّداً بـ38 ثانية |

### ٥.٣ الخطوات التنفيذية (بدون تنفيذها الآن)

```bash
# 1) الأسرار في Cloudflare — لا تُكتب في wrangler.toml ولا تُلصق في المحادثة
cd cloudflare-worker
npx wrangler secret put GROQ_API_KEY        # يُلصق في الطرفية عند الطلب؛ لا يُطبع ولا يُسجَّل
npx wrangler secret put GEMINI_API_KEY      # فقط إن أُضيف مسار REST؛ Firebase AI لا يحتاجه

# 2) التحقق من وجودهما دون كشفهما
npx wrangler secret list
```

**3) شيفرة الـWorker (مخطط، لا تعديل في هذا التحقيق):**

```js
// worker/src/upstream.js — مزوّد خارجي واحد، بميزانية داخل الـ38 ثانية
async function callGroq(env, body, deadline) {
  if (!env.GROQ_API_KEY) return null;                    // غير مُهيّأ ≠ عطل
  const res = await fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: `Bearer ${env.GROQ_API_KEY}` },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(Math.max(1000, deadline - Date.now())),
  });
  if (res.status === 429) return { status: 429, retry_after: res.headers.get("retry-after") };
  if (!res.ok) return { status: res.status };            // لا جسم ولا مفتاح في السجل
  const doc = await res.json();
  return { text: doc?.choices?.[0]?.message?.content ?? "" };
}
```

**4) التوجيه والشفافية:** `POST /v1/chat/completions` يجرّب `env.AI` أولاً؛ عند إشباع أو خطأ غير حاسم ينتقل إلى Groq، ويُعلن في التغليف `provider: "groq"` مع `model`. الحالة تُنشر في `/health` (`providers: { workers_ai: true, groq: false }`) دون أي قيمة مفتاح.

**5) بعد النجاح الحيّ:** احذف خطوة الحقن `Inject build-time AI key` من `main.yml` وامسح سرّ `GROQ_API_KEY` من GitHub، وأزل مزوّد Groq من `AssistantProviderChain` (يبقى كوداً خاملاً لفترة سماح).

**6) افترض أن المفتاح المسرَّب **عام**: أي مفتاح دخل APK منشوراً يجب تدويره قبل أو بعد النقل — لا فرق.

### ٥.٤ مخاطر يجب معرفتها قبل التنفيذ

1. **حصة Cloudflare المجانية** (4006) هي العائق الحالي للبوابة نفسها — إضافة مزوّد ثانٍ لا تعالجها، لكنها تجعل الفشل مرئياً وقابلاً للتفسير.
2. **حدود subrequests** في الـWorker (50) لا تُهدَّد بسلسلة من اثنين.
3. **الحمل على Groq من عنوان Cloudflare واحد**: قد يظهر 429 أسرع عند الذروة (كل الأطباء عبر IP واحد) — لذلك يبقى Workers AI هو الأساسي، وGroq احتياطياً، وهو عكس ترتيب اليوم في محلّل الحالات.
4. **لا تُسجّل المفتاح ولا جسم الطلب**: سياسة الـWorker قائمة على «صفر بيانات مريض» و«صفر أسرار في الشجرة»؛ أي `console.log` للمفتاح يخالف ذلك.

---

## ٦. ما يجب أن يُصلَح بغضّ النظر عن النقل (نتائج مباشرة)

| # | النتيجة | الأثر | المرجع |
|---|---|---|---|
| ١ | المفتاح داخل APK | حصة مشتركة + تسريب | `main.yml:103` |
| ٢ | خريطة محلّل الحالات لا تسجّل CLOUDFLARE (مُصحَّح: الطبقة كانت تُبنى عند الطلب، فالعيب في الإفصاح لا في الترتيب) | خريطة المضيف لا تصف سلسلتها، ونسخة جديدة لكل حلّ | `MainActivity.kt:226-230` · `AiCaseFailoverOrchestrator.kt:346-353` |
| ٣ | `GeminiRestChatProvider` غير موصول | شيفرة تُعطي انطباعاً بوجود مسار Gemini مستقل | لا instantiation |
| ٤ | لا مسبار حيّ لأي مزوّد خارجي في CI | «فعّال/منتهي» يبقى تخميناً | `capture-evidence.mjs` |
| ٥ | مفتاح Firebase بلا تقييد APIs موثَّق في الشجرة | خطر إساءة استخدام | `app/google-services.json` |

---

## ٧. إعادة إنتاج الأدلة

```bash
# 1) أين يُحقن المفتاح (أسماء فقط، بلا قيم)
grep -n "GROQ_API_KEY" .github/workflows/main.yml app/src/main/java/com/example/core/security/*.kt

# 2) هل هناك مفتاح حقيقي في الشجرة أو السجل؟ (يطبع بادئة/طول فقط)
python3 - <<'PY'
import re, subprocess
pat = re.compile(rb'(gsk_[A-Za-z0-9_\-]{6,}|AIza[A-Za-z0-9_\-]{20,})')
out = subprocess.run(["git", "grep", "-h", "-E", r"gsk_[A-Za-z0-9_-]{6,}|AIza[A-Za-z0-9_-]{20,}"], capture_output=True).stdout
for m in pat.finditer(out):
    v = m.group(0).decode()
    print(f"prefix={v[:9]!r} len={len(v)}")   # لا تُطبع القيمة الكاملة
PY

# 3) مسار الاتصال المباشر
grep -n "api.groq.com" app/src/main/java/com/example/domain/model/AiProviderModels.kt
grep -n "generativelanguage" app/src/main/java/com/example/data/remote/ai/GeminiRestChatProvider.kt

# 4) هل يعرف الـWorker أياً منهما؟
grep -rn "GROQ\|GEMINI" cloudflare-worker/src/ cloudflare-worker/wrangler.toml   # المتوقع: صفر
```

---

## ٨. المصادر الخارجية المستخدمة

- Google — *Available regions for Google AI Studio and Gemini API*: اليمن **مدعومة** (اطُّلعت 2026-12-13) — <https://ai.google.dev/gemini-api/docs/available-regions>
- Firebase — *AI Logic FAQ*: تفويض Gemini Developer API عبر حساب خدمة مُدار، ولا حاجة لمفتاح Gemini في العميل — <https://firebase.google.com/docs/ai-logic/faq-and-troubleshooting>
- Firebase Blog — *Ship AI features securely*: لا تُفعّل `generativelanguage.googleapis.com` على مفتاح Firebase العميل؛ App Check إلزامي — <https://firebase.blog/posts/2026/12/secure-gemini-api-client-apps>
- أدلة داخلية: `docs/AUDIT_AI_PIPELINE.md` (تشخيص 8000ms) · `docs/FIREBASE_GEMINI_FAILOVER_AUDIT.md` (تشخيص App Check) · `docs/REPORT_PR014.md` (السقوف).

---

## ٩. ملاحظة أمان نهائية

- **لا مفتاح حقيقي في Git، ولا في تاريخه** — هذا أُثبت بفحص كل الـcommits.
- **لكن مفتاح Groq موجود داخل الـAPK المنشور**، ومفتاح Firebase عام بطبيعته. الافتراض الصحيح: كل ما دخل بناءً منشوراً = **عام**.
- **يجب تدوير** `GROQ_API_KEY` و`CF_API_TOKEN` و`GEMINI_API_KEY` (الأخيران مرّا نصاً في محادثات سابقة) — ولم يُطبع أي منها في هذا المستند.
