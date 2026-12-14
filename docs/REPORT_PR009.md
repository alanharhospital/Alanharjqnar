# PR-009 — مرونة عند الشبكة البطيئة: 8 ثوانٍ ← 40، و503 ← نسخة احتياطية بلا جرعات

**سبب واحد لكل عطل، وثلاثة أعراض:** التطبيق كان يقطع الطلبات السليمة عند 8 ثوانٍ، والـWorker كان يردّ 503
لعدم وجود مخزن كبسولات، ومسبار الصحة كان يعطي 7 ثوانٍ لشبكة 4G باردة. الأول والثالث كانا **صحيحين في
الكود وخاطئين في الواقع**؛ والثاني كان قراراً من PR-008 نقضه الميدان.

> **ملاحظة على الفرع:** الطلب ذكر `git checkout -b fix/clinical-timeout-and-capsule-503`. الجلسة مقيَّدة
> بفرعها `arena/245b17ac-alanharjqnar` ولا يمكنها إنشاء فرع آخر أو النشر عليه؛ لذلك كل العمل (والـcommit)
> على الفرع الحالي، وهو نفسه الفرع الذي يشير إليه PR #3.

## ١. «GROQ: no response within 8000ms»

**السبب الحقيقي ليس مهلة Groq.** السقف `TIER_CEILING_MS = 8_000` كان يُلفّ به **كل** مزوّد، بما فيهم
المزوّد الأول Cloudflare — وهو توليد حقيقي يتراوح على هذا الحساب بين 5.3 و12.9 ثانية، ويحدّه مؤقّت الخادم
عند 38 ثانية. أي أن التطبيق كان يلغي إجابات سليمة عند الثانية الثامنة، ويكتب الرسالة نفسها للمزوّدين
الاثنين. إصلاح مهلة النقل وحدها كان سيترك السقف يقتل الطلب في اللحظة نفسها.

| ما | قبل | بعد |
|---|---|---|
| `GroqChatProvider` connect / read | 8s / 8s | **30s / 35s** |
| `HospitalCredentials` GROQ | 7s / 12s | **30s / 35s** |
| سقف المزوّد الأول | 8s | **40s** (= مهلة القراءة، فلا يصبح هو المهلة) |
| سقف المرشّح البديل (Groq) | 8s (مشترك) | **37s** (35s + هامش) |
| الميزانية الكلية للشلال | لا شيء | **40s** (وهي الوعد المكتوب على الشاشة) |
| نقل الكبسولات (OkHttp) | 8s / 12s / 15s | **30s / 35s / 40s** |

- `ceilingFor(providerType)`: لكل مزوّد سقفه، مقيَّداً بالمتبقي من الميزانية — فلا يمنح مزوّد متعطّل نافذة
  ثانية كاملة. ولا يبدأ مزوّد بميزانية أقل من 3 ثوانٍ (كان سيصنع المهلة التي سيشكو منها).
- نص الفشل عند انقضاء المهلة صار: **«الشبكة بطيئة حالياً، جاري محاولة الجلب...»** بدل `no response within Nms`.
- ملاحظة أمانة: `writeTimeout` غير موجود في `HttpURLConnection` (مسار Groq)، فلا أضفت ثابتاً لا يفعل شيئاً؛
  والعميل الذي فيه `writeTimeout` حقاً هو OkHttp، وهو مسار الكبسولات، وأرقامه أعلاه.

## ٢. `HTTP 503` في الصومعة السريرية

`GET /capsules/{key}` كان يردّ 503 حين لا يوجد مخزن KV مربوط (PR-008، بقصد التمييز بين «غير مرفوعة» و«غير
موجودة»). ميدانياً: **لا كبسولة مرفوعة على الإطلاق**، فكل جهاز يرى خطأ خادم أحمر.

| الحالة | قبل | بعد |
|---|---|---|
| مخزن غير مربوط | 503 | **200** + `X-Capsule-Provisional: true` |
| قراءة المخزن تفشل | 502 | **200** نسخة احتياطية (تُسجَّل في `console.warn`) |
| مفتاح غير موجود في مخزن مربوط | 404 | **200** نسخة احتياطية |
| بيانات مخزَّنة | 200 | 200 — البيانات الحقيقية تفوز دائماً |
| مفتاح غير صالح / `../` | 400 | 400 (لم يتغيّر: هذا حماية لا خطأ) |

**والجزء الذي كان سيجعل هذا خطراً:** التطبيق يخزّن أي كبسولة ناجحة سبعة أيام. لو حُفظت النسخة الاحتياطية
لكانت «نص مؤقت» يعيش أسبوعاً ويُقرأ كمنشور. لذلك:

1. `CapsuleReview.isProvisional` + `CapsuleError.PROVISIONAL` صارا حالة من الدرجة الأولى.
2. `ClinicalCapsuleRepository` **لا يكتب** نسخة احتياطية في الكاش إطلاقاً، وتُرجّح الكبسولة الحقيقية
   القديمة عليها إن وُجدت.
3. الشاشة تعرض شريط تحذير قبل الأقسام الأربعة: «نسخة احتياطية مؤقتة … لا تُؤخذ منها أي جرعة».

**ولا جرعة واحدة ولا مرجع مُختلق:** النسخة الاحتياطية تخدم مخطط `alanhar.clinical_capsule/1` كاملاً (حتى
يمكن للتطبيق عرضها)، وفيه `quadrant_2_dosing.items = []` مع `sourced: false` وسبب مكتوب، و
`quadrant_4_references = []` — لأن مرجعاً بـ`sha256` لم نقرأه هو مصدر مُختلق. الحقول المسطّحة التي طلبها
الطلب (`monograph`, `actions`, `contraindications`, `references`) موجودة كما هي، لكن `references` نصّ
يُحيل إلى فهرس القسم الأول لا إلى استشهاد وهمي.

## ٣. المؤشّر الأحمر

`probePrimaryGateway` كان يعطي 7 ثوانٍ (`timeoutMs: Int = 7_000`) لمسبار يعمل مرة واحدة عند أول تركيب،
على نفس شبكة 4G التي أُصلحت مهلها للتو: راديو بارد ⇒ فشل المسبار ⇒ مؤشّر أحمر قبل أن يغادر أول طلب الجهاز.
صار **15 ثانية** (`PROBE_TIMEOUT_MS`)، والرابط هو `CloudflareWorkersAiProvider.HEALTH_ENDPOINT`
= `https://ai.alanharhospital.com/health` (تحقّقه فحوص PR-007: مسح كل `app/src/main/java` بحثاً عن
`workers.dev`). والـ`/health` صار يسمّي نفسه: `{"status":"ok","service":"alanhar-clinical-gateway",...}`.

## ٤. الثوابت التي لم تُمَس

| الثابت | الحالة |
|---|---|
| Room `version = 3` | `grep -n "version = " JournalDatabase.kt` → `172: version = 3` — لا هجرة ولا كيان جديد |
| `docs/gate_hashes.txt` | **14/14 OK** — لم يُعدَّل أي ملف محمي |
| عقد الأقسام الأربعة | بلا تغيير في البنية؛ أُضيف شريط تحذير *قبل* الأقسام فقط |
| فحوص الجرعات | `CAPSULE 229` (كانت 202)، و`verify-gateway 83` (كانت 79) — زيادة لا مساس |
| حجم APK | يُقاس في CI بعد الدفع (السقف 38,000,000) |

## ٥. التحقق

```
$ ./verification/run_all_checks.sh
  CLOUDFLARE     CLOUDFLARE GATEWAY CHECKS PASSED     # سقوف جديدة + النسخة الاحتياطية
  CAPSULE        CAPSULE READER CHECKS PASSED (229)    # +27 فحصاً للنسخة الاحتياطية
  DUAL-CASCADE   DUAL CASCADE CHECKS PASSED            # 30/35s + الشلال لا يعلّق
  ASSISTANT      ASSISTANT SCREEN CONTRACT PASSED      # السقف والميزانية
  GATE-HASHES    14/14 OK
  WORKER-GATEWAY GATEWAY VERIFY PASSED (83 passed, 0 failed)
ALL VERIFICATION SUITES PASSED
```

فحوص جديدة تستحق التسمية: `provisional.never.cached` (لا كتابة كاش)، `provisional.loses.to.stale.real`
(القديم الحقيقي يفوز)، `provisional.worker.never.503`، `groq.timeout.under.fallback.ceiling`،
`cf.ceiling.is.primary.read`، `cf.total.budget.is.screen.promise`.

## ٦. ما تغيّر في الملفات

`AiRoutingGateway.kt` · `GroqChatProvider.kt` · `HospitalCredentials.kt` · `AlQahwiAssistantSection.kt`
(تعليق المسبار) · `AndroidCapsuleSupport.kt` · `ClinicalCapsule.kt` · `CapsuleEndpoint.kt` ·
`ClinicalCapsuleRepository.kt` · `ClinicalCapsuleSection.kt` · `cloudflare-worker/src/gateway.js` ·
`verify-gateway.mjs` · `smoke-live.mjs` · `verification/{ClinicalCapsuleCheck,CloudflareGatewayCheck,
DualCascadeCheck,AssistantScreenContractCheck}.kt` ·
`toolbox/capsules/emit_provisional_fixture.mjs` + `verification/fixtures/capsules/provisional_malaria.json`.

---

## ٧. الدليل الحيّ بعد النشر (2026-12-14)

**نشر الـWorker:** `Deploy Clinical Gateway` → run `49210830795` ✅ — `GATEWAY VERIFY PASSED (83)` +
`RUNTIME VERIFY PASSED (11)`، ثم `LIVE GATEWAY PASSED — 4/4` (ملاريا 3429 محرفاً · تهوية 6791 ·
ما قبل الإرجاج 4336 · RSBI 3546).

**بناء APK:** `Build & Publish Free APK` → run `49210828106` ✅، والوظيفتان خضراوان (Build + Probe).
`APK SIZE GATE PASSED` — **36,966,916 بايت** من سقف 38,000,000 (97.3%، داخل هامش 3%)؛ حزمة
الـartifact `Al-Anhar-Journal-APK` = 35,824,757 بايت. و`ALL VERIFICATION SUITES PASSED` +
`GATE-HASHES 14/14` نُفِّذا في CI نفسه.

**`--verify` على النطاق الرسمي** (mode=verify، بلا توكن) — الأربعة PASS:

| الطلب | الرد | الدليل |
|---|---|---|
| `GET /health` | 200 | `status:"ok"` |
| `GET /v1/chat/completions` | 404 | مقبول (المسار للـPOST) |
| **`POST /v1/chat/completions`** | **200** | الجواب يحوي `2.4` |
| **`GET /capsules/malaria`** | **200** | `{"status":"provisional_offline","provisional":true,…,"quadrant_2_dosing":{"items":[]…}}` |

هذا هو العطل الثاني مغلقاً على النطاق الرسمي: **503 ← 200** بجسم مُعلَّم صراحةً كنسخة احتياطية، وبلا جرعة
واحدة فيه.
