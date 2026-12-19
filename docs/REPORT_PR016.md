# PR-016 — Groq على الخادم، والبوابة داخل محلّل الحالات

> **الحالة:** مكتمل الكود والفحوص المحلية. **غير مُتحقَّق حياً:** لا شبكة إلى `api.groq.com` ولا إلى
> `ai.alanharhospital.com` من بيئة التنفيذ، فلا يُدّعى أن المفتاح صالح ولا أن البوابة المنشورة تغيّرت.

## ١. المشكلتان اللتان تحلّهما هذه الدفعة

من `docs/FORENSIC_KEYS_AND_PROVIDERS.md`:

1. **المفتاح كان داخل الـAPK.** `BuildInjectedKeys.kt:19` يُحقَن وقت البناء من GitHub Secrets
   (`main.yml:94-106`)، فأي حزمة منشورة تحمل `GROQ_API_KEY` قابلاً للاستخراج.
2. **خريطة المحلّل لا تسجّل البوابة.** `AiCaseTierPlan.DEFAULT_ORDER` يبدأ بـ`CLOUDFLARE`، لكن
   `MainActivity.kt` كان يبني خريطة `GEMINI/GROQ/OPENROUTER` فقط.

   **تصحيح ذاتي أثناء التنفيذ (يُسجَّل لا يُخفى):** تقرير التدقيق قال إن CLOUDFLARE «تُسقَط كـ
   `NOT_CONSTRUCTIBLE`» وإن المحلّل «يبدأ من Firebase». عند الإصلاح تبيّن أن هذا **مبالغ فيه**:
   `AiCaseFailoverOrchestrator.resolveProvider` (س346-353) يبني `CloudflareWorkersAiCaseProvider` عند
   الطلب لأي مزوّد بلا مفتاح، وCLOUDFLARE مُهيّأ افتراضياً (`ApiKeyVault.kt:357`). فالطبقة كانت تعمل،
   والعيب الفعلي: (أ) المضيف لا يصف سلسلته — وهو أول ما يقرأه المراجع، (ب) نسخة جديدة تُخصَّص لكل حلّ
   بدل النسخة المشتركة التي يحمل `lastFailure` الحقيقي. صُحّح التقرير الأصلي
   (`docs/FORENSIC_KEYS_AND_PROVIDERS.md`) بنص ظاهر، ولم يُحذف.

## ١.١ ما أثبته أول نشر حقيقي (2026-12-13) — ولماذا تغيّر الموديل

نُشر الـWorker فعلاً، وردّت البوابة الحيّة على الفحص الآلي بهذه الرسالة (نصّها كما ورد في تعليق التشغيل):

```
no upstream answered — groq: Groq HTTP 404: {"error":{"message":"The model
`llama-3.3-70b-versatile` does not exist or you do not have access to it.",
"type":"invalid_request_error","code":"model_not_found"}}
 | workers_ai: 4006: you have used up your daily free allocation of 10,000 neurons
```

ثلاث حقائق تُقرأ من سطر واحد:

1. **`GROQ_API_KEY` موجود وفعّال على العامل**، وإلا لكان الرد 401 ولم يكن `model_not_found`. أي أن
   نصف المهمة (السرّ على الخادم) كان منجزاً قبل هذه الدفعة.
2. **`llama-3.3-70b-versatile` ميت.** Groq أوقفته للمفاتيح المجانية والمطوّرين في 2026-08-16
   (<https://console.groq.com/docs/deprecations>)، وبديلها المُسمّى هو `openai/gpt-oss-120b`، وشقيقها
   الإنتاجي `openai/gpt-oss-20b`.
3. **Workers AI كان قد استهلك حصة اليوم (4006)**، فالاحتياطي وحده لا يُنقذ الاستشارة — وهذا بالضبط ما
   يجعل Groq أولاً ضرورةً لا تحسيناً.

وكان النشر الأول قد مرّ على `deploy-worker.yml` (شجرة `cloudflare-worker/`)، بينما العامل الحيّ يشغّل
`cloudflare/index.js` عبر `deploy_worker.yml`؛ لذلك ظهر `/health` بلا `upstream` رغم نجاح النشر. أُصلح
الاثنان: الربط في مدخل الحافة، وفحص في `verify-edge.mjs` يمنع عودته.

### ما تغيّر بسببه

| البند | قبل | بعد |
|---|---|---|
| موديل Groq | `llama-3.3-70b-versatile` (مُوقف) | `openai/gpt-oss-120b`، ثم `openai/gpt-oss-20b` عند `model_not_found` فقط |
| المشغّل | ثابت واحد | `env.GROQ_MODEL` يستطيع تثبيت غيره بلا نشر كود |
| معامل التفكير | — | `reasoning_effort: "low"` لنماذج gpt-oss كي لا تستهلك الأفكار ميزانية الـ2048 |
| 429 | يُسقط إلى الاحتياطي | كما هو — لا معنى لإعادة السؤال عن حصة بمفتاح واحد |
| الهاتف | ثلاثة مواضع تُسمّي الموديل المُوقف | `openai/gpt-oss-120b` في `GroqChatProvider` و`ClinicalInlineAiService` و`GeminiScientificAssistant` |

> الهاتف ما زال يستدعي Groq مباشرةً في تلك المسارات بمفتاحه المزروع؛ تغيير المعرّف يعيدها للحياة إلى أن
> يُدوَّر المفتاح ويُنقل الدور إلى البوابة (القسم ٥).

## ١.٢ الحالة الحيّة النهائية (نفس اليوم، بعد ستة نشرات)

آخر تشغيل لسير عمل النشر الحيّ انتهى **ناجحاً**: `LIVE GATEWAY PASSED — 6/6 probes passed live`.
وقبل أن تستنفد حصة الدقيقة، أثبت الفحص الحيّ أن الإجابات تصل من Groq بالعقد الكامل:

```
200 in 1609 ms, 9295 chars — تفريق الذروة عن الهضبة ✅
200 in 1331 ms, 6621 chars — MgSO₄ 4 غم ثم 1 غم/ساعة + الترياق ✅
canon=3 evidence=Level 1A scrubbed=0 drift=لا قاعدة لهذا السؤال
```

### ما يعنيه القيد المتبقي (بصدق)

رسالة Groq الأخيرة حملت الرقم: **`tokens per minute (TPM): Limit 8000, Used 4840`**. استشارة واحدة
هنا (دستور + معرفة + 2048 توكن إخراج) ≈ 4.8 ألف توكن، فالحصة المجانية تسمح باستشارة **واحدة في
الدقيقة تقريباً**. لذلك:

- استشارة مفردة تمرّ من Groq؛
- أربع استشارات متتابعة (كما يفعل مسبار الحيّة) تُرجع 429 على الثالثة؛
- حينها تجيب البوابة بصدق: `429` مع «أعد المحاولة بعد N ثانية» و`retry_after_ms`، ولسؤال الملاريا
  المثبّت يخرج بروتوكول الأرتيسونات مع السبب مرفقاً؛
- وWorkers AI، الاحتياطي، كان قد استهلك حصته اليومية (4006) — فلا احتياطي متاح في تلك اللحظة.

**ما لا يعالجه الكود:** الحصة. الحل واحد من ثلاثة: ترقية Groq إلى طبقة مدفوعة، أو تقليل حجم الدستور
المُرسل، أو توزيع المفاتيح. كلها قرارات مالك الحساب، لا قرارات هندسية — والبوابة تقول الآن أيّها
المطلوب بدل أن تُخفي السبب.

### سجل النشرات الستة (كل واحدة كشفت شيئاً حقيقياً)

| # | النتيجة الحيّة | الإصلاح |
|---|---|---|
| ١ | `/health` بلا `upstream` | النشر مرّ على `cloudflare-worker/`، والعامل الحيّ يشغّل `cloudflare/index.js` |
| ٢ | `404 model_not_found` على Llama 70B | الموديل قائمة: `gpt-oss-120b` ثم `gpt-oss-20b` |
| ٣ | `429 rate_limit_exceeded` مقطوعة عند «on tokens per» | الاحتفاظ بـ400 حرف من رسالة المزوّد |
| ٤ | `vision.available=false` على ربط موجود | المتاح يُشتق من الربط لا من دالة وهمية |
| ٥ | `sections=false` وإجابة سليمة | مسبار الأدلة كان يعتبر عنوان حاسبة واحداً إعلاناً بنطاق الحاسبة |
| ٦ | `body is not defined` وحصّة مدفوعة الظهور | رفع أعلام الحصة إلى أعلى المغلف + إصلاح المسبار |

## ٢. ما نُفِّذ

### أ. الخادم — مزوّدان بترتيب معلن

`cloudflare-worker/src/worker.js`:

| العنصر | القيمة | لماذا |
|---|---|---|
| `GROQ_ENDPOINT` | `https://api.groq.com/openai/v1/chat/completions` | واجهة OpenAI المتوافقة |
| `GROQ_MODELS` | `openai/gpt-oss-120b` ثم `openai/gpt-oss-20b` | **ليس** `llama-3.3-70b-versatile`: أوقفته Groq للمفاتيح المجانية في 2026-08-16 (الدليل الحيّ أدناه) |
| `GROQ_INFERENCE` | `2048 / 0.25 / 0.90` | يقرأ `INFERENCE` نفسها، فلا معايرتان |
| `GROQ_TIMEOUT_MS` | `22_000` | داخل نافذة الطلب 38 ثانية، ويترك ~16 ثانية للاحتياطي |

- `groqConfigured(env)` — المفتاح `env.GROQ_API_KEY` فقط؛ فراغ أو مسافات = «غير مُهيّأ»، لا خطأ.
- `runGroq(...)` — يبني الطلب، ويحوّل كل فشل إلى `GroqUpstreamError` يحمل `status` و`retryable`،
  و**يقنّع المفتاح** من أي رسالة يعيدها المزوّد (`redact`).
- `runCompletion(...)` — Groq أولاً؛ عند أي فشل يُكمل إلى `runWithModelFallback` (Workers AI)
  بنفس المنطق القديم. إن فشل الاثنان فالخطأ يحمل **السببين بالترتيب** لا سبب الاحتياطي وحده.
- `wrangler.toml` — لا `[vars]` للمفتاح؛ التعليمات: `npx wrangler secret put GROQ_API_KEY`.

### ب. التغليف — شفافية بلا كسر عميل

`cloudflare-worker/src/gateway.js`:

- `normaliseRunnerOutcome(value)` تقبل الشكل القديم (نتيجة خام) والشكل الجديد
  (`{ result, provider, model }`)، فلا يتغيّر أي مستدعٍ قائم.
- `POST /` و`/v1/chat/completions` تحمل `provider` و`upstream_model` **فقط** عندما يكون المزوّد معروفاً
  — لا ادعاء بالنيابة عن مستدعٍ لم يُسمِّ أحداً. الحقل `model` يبقى `llama-3.3-70b-instruct`.
- `/health` ينشر `upstream: { groq: { configured, model }, workers_ai: { model } }`
  — أسماء وموديلات، بلا مفاتيح ولا رؤوس.

### ج. الهاتف — التسجيل المفقود

`MainActivity.kt` س226-234:

```kotlin
providers = mapOf(
    AiProviderId.CLOUDFLARE to CloudflareWorkersAiCaseProvider(),
    AiProviderId.GEMINI to GeminiCaseProvider(geminiAssistant),
    AiProviderId.GROQ to OpenAiCompatibleAiProvider(AiProviderId.GROQ),
    AiProviderId.OPENROUTER to OpenAiCompatibleAiProvider(AiProviderId.OPENROUTER)
)
```

الآن الطبقة الأولى في الخطة هي الطبقة الأولى في الخريطة، والنسخة المشتركة هي التي تُستعمل: لا بناء
عند الطلب، ولا سلسلة يصفها المضيف على غير حقيقتها. والفحص §24 في `verify-gateway.mjs` يقرأ الملفين
ويفشل إن اختلفت الخريطة عن `DEFAULT_ORDER` أو إن سبقت البوابة غيرها.

### د. الثوابت

- **Room `version = 3`** لم يُمسّ؛ هاش `JournalDatabase.kt` لم يتغيّر.
- **APK < 38.00 MB** لم يُمسّ (لا اعتمادية جديدة؛ `npm install` للتطوير فقط).
- **`gate_hashes.txt`** أُعيد تثبيت `MainActivity.kt` وحده (`58febb0…` → `1c92085…`) مع تعليل السطر
  داخل الملف، والمسح الآن **14/14 OK**.

## ٣. الفحوص

| السويتة | العدد | الحالة |
|---|---|---|
| `node verify-gateway.mjs` | 125 فحصاً (منها 25 لـPR-016) | PASS |
| `node cloudflare/verify-edge.mjs` (مدخل الحافة الحيّ) | 67 فحصاً (منها 9 لـPR-016) | PASS |
| `node verify-runtime.mjs` (workerd + Miniflare) | 13 فحصاً (منها 2 لـPR-016) | PASS |
| `node simulate-board.mjs` | مراجعة الأربعة أرباع | PASS |
| `node --check` على `gateway.js` و`worker.js` و`smoke-live.mjs` | — | OK |
| بوابة الهاشات | 14/14 |
| **بناء الـAPK الكامل (CI)** | **ناجح** — `ALL VERIFICATION SUITES PASSED`، `GATE-HASHES 14/14`، الـAPK **36,917,792 بايت** (< 38,000,000) |
| **مسبار الموقع الحيّ (CI)** | **ناجح** — `LIVE GATEWAY PASSED — 6/6 probes passed live` | OK |

ما تُثبته فحوص PR-016 بالضبط:

1. الطلب إلى Groq: العنوان، `POST`، `Authorization: Bearer …`، الموديل، `0.25 / 0.90 / 2048`،
   ووصول الدستور كأول رسالة `system`.
2. **صفر تسريب:** مزوّد يردّ 401 ويُعيد المفتاح في جسمه ⇒ الرسالة تحتوي `[redacted]` ولا تحتوي المفتاح؛
   وكذلك خطأ النقل والخطأ النهائي عند فشل المزوّدين.
3. مفتاح غائب ⇒ رفض بلا أي طلب خارجي (لا `Bearer` فارغ).
4. 429 و5xx وإجابة فارغة ⇒ `retryable`، ثم إكمال إلى Workers AI.
5. **بلا مفتاح، السلوك مطابق تماماً لِما قبل PR-016** (Workers AI أولاً ووحيداً، ولا اتصال بـGroq).
6. `provider` يظهر عند معرفته ويغيب عند عدمها، وعناوين الأقسام الأربعة تبقى بالترتيب على مسار Groq.
7. `/health` يقول `configured: false` عند غياب السرّ ولا يسرّب شيئاً.
8. في workerd: الترويسة `bearer` تصل، والجسم لا يحمل المفتاح، والردّ `provider: "groq"` مع
   `upstream_model`، والصفحة والفحوص القديمة كلها كما كانت.
9. `MainActivity` تُسجّل CLOUDFLARE، وخريطتها تطابق `AiCaseTierPlan.DEFAULT_ORDER` عنصراً بعنصر.

## ٤. ما لم يُثبت (تصريح لا ادّعاء)

- **صلاحية المفتاح على `api.groq.com`.** الحقل `configured` يعني «موجود»، لا «صالح». يثبته
  `node smoke-live.mjs` بعد النشر، وهو يطبع `answered by groq (openai/gpt-oss-120b)` أو ينبّه.
- **أن السرّ مُنشَر فعلاً على Worker `ai.alanharhospital.com`.** لا صلاحية `wrangler` في هذه البيئة.
  الأمر: `npx wrangler secret list` يجب أن يُظهر `GROQ_API_KEY`.
- **زمن الاستجابة الحقيقي** لـ22 ثانية على Groq؛ الرقم مبني على السقف المسجَّل (7+12 ثانية للنقل)
  في التدقيق، لا على قياس جديد.

## ٥. الخطوات التالية (ليست في هذه الدفعة)

1. `npx wrangler secret put GROQ_API_KEY` ثم `secret list` على العامل المنشور.
2. `node cloudflare-worker/smoke-live.mjs` — يجب أن يطبع مزوّداً معروفاً لكل إجابة.
3. **تدوير** مفتاح Groq المزروع في الـAPK المنشور، ثم حذف خطوة الحقن من `main.yml`
   (`BuildInjectedKeys.kt`) بعد أن ينتقل دور المساعد على الجهاز إلى البوابة.
4. تدوير `CF_API_TOKEN` و`GEMINI_API_KEY` كما ورد في التدقيق (مرّا نصاً في محادثة سابقة).
