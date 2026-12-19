# تشخيص معماري: سلسلة مزوّدي الذكاء الاصطناعي وعدّاد الـ 8000ms

**النطاق:** عميل Android (مساعد «القحوي» داخل `ClinicalIntelligenceScreen`) + بوابة `cloudflare-worker`.
**الحالة:** تشخيص **بلا أي تعديل على الشيفرة**. لا حزمة تحقق عُدّلت، ولا ثابت، ولا Room (يبقى `version = 3`).
**المرجع في الشجرة:** `120bd31` · **التاريخ:** 2026-12-13
**حالة التنفيذ:** ✅ **نُفِّذ في PR-014** — `docs/REPORT_PR014.md`. هذا الملف يبقى كما هو (سجل تشخيص)،
والتقرير الجديد يوثّق ما تغيّر ولماذا، وما اكتُشف أثناء التنفيذ وما لم يُحلّ.

---

## ٠. الحكم في سطر واحد

الرسالة `The AI provider call failed. Reason: GROQ: no response within 8000ms` **ليست خطأ Groq**.
هي رسالة **عميل** يصدرها التطبيق نفسه عندما يقطع الاتصال بسقف ميزانية مقداره 8 ثوانٍ
(`AiRoutingGateway.kt:645`)، وهذا السقف **أصغر من زمن استجابة البوابة الرسمية نفسها** التي قيست في
تشغيلات النشر الحقيقية بين **11,352 و12,911 مللي ثانية**. أي أن المزوّد الأول لا يمكن أن يفوز في هذه
البناء أبداً، فيصل الطبيب دائماً إلى المزوّد الثاني، ثم إلى السقف نفسه مرة أخرى.

---

## ١. الشجرة الكاملة — من ضغطة «اسأل» إلى النص على الشاشة

### ١.١ المسار الحرفي

```
الشاشة      AlQahwiAssistantSection.kt:266   val ask: (String) -> Unit = { q -> … }
            AlQahwiAssistantSection.kt:281   gateway.answer(q, therapeutics, isArabic)   ← حالة مع متلازمة
            AlQahwiAssistantSection.kt:290   gateway.answer(q, isArabic)                 ← سؤال حر
                     ↓ (Dispatchers.IO، داخل runCatching)
البوابة     ClinicalIntelligenceScreen.kt:319–347  بناء HospitalAssistantGateway
                                                   networkProviders = AssistantProviderChain.networkProviders { vault.getKey(it) }
                                                   logger = Log.w("AssistantCascade", …)
                     ↓
المحرّك     AiRoutingGateway.kt:409–428 (المسار المرتبط) / 456–483 (المسار الحر)
            for (provider in networkProviders) {
                withTimeoutOrNull(perTierCeilingMs) { provider.generate(…) }   ← :411 / :458
                …
                lastFailure = shortFailure(provider.providerType, tierError)   ← :427 / :482
            }
                     ↓
المزوّدون   AssistantProviderChain.kt:47–59
            ①  CloudflareWorkersAiProvider()                    →  https://ai.alanharhospital.com/v1/chat/completions
            ②  GroqChatProvider(keyProvider = vault.getKey(GROQ))
                                                                →  https://api.groq.com/openai/v1/chat/completions
                     ↓
الطرف الأخير OfflineGroundingComposer + TwoTierClinicalFormatter  (بلا شبكة، لا يفشل)
```

### ١.٢ أين يأتي «القسم 1» و«القسم 2»

* **القسم 1** لا يأتي من أي مزوّد: هو `localEvidence(question, isArabic)` — كبسولات المستشفى وHarrison
  (`AiRoutingGateway.kt:448` وما بعدها). ولهذا نجح القسم 1 بينما فشل القسم 2: **الأول محلي لا يعرف الشبكة**.
* **القسم 2** هو `analysis` من المزوّد الفائز، أو — عند فشل الجميع — سطر الفشل الحرفي:

```kotlin
// AiRoutingGateway.kt:826-827
(if (isArabic) "تعذّر الاتصال بمزوّد الذكاء الاصطناعي.\nالسبب: "
 else "The AI provider call failed.\nReason: ") + failureDetail.trim()
```

وهذا هو **حرفياً** نص الشكوى، و`failureDetail` هو `lastFailure` من `shortFailure`.

### ١.٣ هل الـfailover في العميل أم في الخادم؟

**في العميل حصراً. الخادم لا يعرف Groq ولا Gemini ولا OpenRouter إطلاقاً.**

| الدليل | النتيجة |
|---|---|
| `grep -rin "groq\|gemini\|openrouter" cloudflare-worker/` | **صفر نتائج** |
| `AssistantProviderChain.kt:47–59` | السلسلة مبنية في التطبيق، بترتيب صريح |
| `AiRoutingGateway.kt:409–428` | الحلقة التي تُجرّب المزوّدين في التطبيق |
| `gateway.js:113` `DEFAULT_TIMEOUT_MS = 38_000` | الخادم يملك مزوّداً واحداً (`env.AI`) ومهلة واحدة |

عندما يرد الـWorker بخطأ (مثل `4006`)، **ينتهي دوره**. لا يوجد في `gateway.js` أي كود يجرّب مزوّداً آخر.
كل ما يحدث بعد ذلك يحدث على الهاتف.

### ١.٤ لماذا ظهر اسم `GROQ` والطبيب يظن أنه يتحدث إلى `ai.alanharhospital.com`؟

لأن `GROQ` هنا **اسم عنصر في enum العميل** (`AiProviderType.GROQ`)، لا خدمة على الخادم. والمفتاح
موجود **على الجهاز**:

```kotlin
// GroqChatProvider.kt:23
private val endpoint: String = "${AiProviderId.GROQ.baseUrl}/chat/completions"
// AiProviderModels.kt:23
baseUrl = "https://api.groq.com/openai/v1"
// Headers: Authorization: Bearer <key من AiKeyVault>   (GroqChatProvider.kt:47)
```

أي: **الهاتف يتصل بـ `api.groq.com` مباشرة**، بمفتاح مخزّن في `AiKeyVault` على الجهاز. الشبكة الرسمية
`ai.alanharhospital.com` هي المزوّد الأول فقط، وليست وسيطاً لكل شيء. هذا قرار معماري قائم — وليس عطلاً —
لكنه السبب المباشر في أن الطبيب رأى اسم طرف ثالث في شاشة مستشفى.

---

## ٢. منشأ عدّاد الـ 8000ms — الملف والسطر بالحرف

### ٢.١ المصدر الوحيد للرقم

| البند | الموضع |
|---|---|
| **الثابت** | `app/src/main/java/com/example/data/remote/ai/AiRoutingGateway.kt:645` — `const val TIER_CEILING_MS: Long = 8_000L` |
| **القاطع** | نفس الملف `:411` و`:458` — `kotlinx.coroutines.withTimeoutOrNull(perTierCeilingMs) { … }` |
| **صياغة النص** | `:514` — `if (error == null) return "$providerType: no response within ${perTierCeilingMs}ms"` |
| **بديل التشخيص** | `:522` — `"assistant tier $providerType did not answer within ${perTierCeilingMs}ms"` |
| **العرض** | `:826-827` — يُحقن في القسم 2 كما هو |

`perTierCeilingMs` قيمته الافتراضية `TIER_CEILING_MS` (المعامل في `:368`، وقائمة المزوّدين في `:356`)، ولا يستدعيه أحد في الإنتاج
بقيمة أخرى — لا في `ClinicalIntelligenceScreen.kt:319` ولا في أي مكان آخر.

### ٢.٢ الجواب على السؤال الثلاثي

* **هل هو `withTimeout(...)` في كوروتين؟** — **نعم، لكنه `withTimeoutOrNull`** وليس `withTimeout`. الفرق
  جوهري: `withTimeoutOrNull` **لا يرمي استثناءً**؛ يعيد `null` ويترك `tierError` فارغاً. ولهذا لا يوجد
  `TimeoutCancellationException` في السجل، ويظهر النص كأن «لا شيء حدث».
* **هل هو `OkHttpClient.Builder().readTimeout(...)`؟** — **لا.** هذا المسار لا يستخدم OkHttp إطلاقاً؛
  النقل هو `HttpURLConnection`:
  * Cloudflare: `CloudflareWorkersAiProvider.kt:322` connect = **10,000**، `:331` read = **40,000**
  * Groq: `HospitalCredentials.kt:42–43` connect = **7,000**، read = **12,000** (تُمرَّر في `AssistantProviderChain.kt:54–57`؛ والقيم الافتراضية في `GroqChatProvider.kt:24–25` هي 8,000/8,000 لكنها ليست المستخدمة في الإنتاج)
* **هل هو مهلة خادم/Worker؟** — **لا.** مهلة العامل `38,000` (`gateway.js:113`)، ولا تُنتج هذا النص أصلاً.

**الخلاصة:** 8,000 هو سقف **ميزانية العميل لكل مزوّد**، وليس مهلة نقل ولا مهلة خادم.

### ٢.٣ كل مواضع `8000` في المستودع (مرتّبة بحسب الصلة)

| الموضع | القيمة | علاقته بالعطل |
|---|---|---|
| `AiRoutingGateway.kt:645` | `8_000L` | **هو السبب** — سقف كل مزوّد |
| `GroqChatProvider.kt:24–25` | `8_000` default | غير مستخدمة في الإنتاج (يُمرَّر 7,000/12,000) — لكنها **مضلّلة** لمن يقرأ الملف وحده |
| `HospitalCredentials.kt:40` | `GEMINI_CONNECT_TIMEOUT_MS = 8_000` | مسار Gemini (Firebase) — خارج سلسلة المساعد الحالية |
| `LiveLiteratureSearch.kt:45` | `8_000L` | بحث أدبيات، لا علاقة |
| `app/src/test/…/AiFailoverAndVaultTest.kt:644,658,682,711,724` | `8000L` | **مهل اختبار** (`System.currentTimeMillis() + 8000`) — لا علاقة، ومصدر لبس متكرر |
| `verification/AssistantScreenContractCheck.kt:119` | `8_000L` | **يفشل البوابة** إن تغيّر الثابت |
| `verification/CloudflareGatewayCheck.kt:266–268` | `8_000L` | **يفشل البوابة** إن تغيّر الثابت |
| `RespiratoryVaultCalculators.kt:1122` · `LabAnalyteCatalog.kt:163` · `clinical_kg`… | حدود سريرية | لا علاقة إطلاقاً |

### ٢.٤ لماذا محاولة «رفع المهلة» السابقة لم تُثمر

ثلاثة أسباب متراكبة، وكلها قابلة للإثبات من الملفات:

1. **الرفع كان في الطبقة الخطأ.** من رفع `readTimeout` لمزوّد لم يمسّ السقف؛ والسقف هو الذي يقطع أولاً:
   `withTimeoutOrNull(8_000)` أقصر من Groq read (12,000) ومن Cloudflare read (40,000). القاطع يسبق النقل
   دائماً، فلا تُستعمل مهلة النقل أبداً.
2. **الرقم مُثبَّت بفحصين صارمين**، وأي تغيير يسقِط حزمة التحقق:
   * `verification/AssistantScreenContractCheck.kt:119` → `check("screen.ceiling.is.8000ms", ceiling == 8_000L)`
   * `verification/CloudflareGatewayCheck.kt:266–268` → `check("cf.ceiling.is.8s", … == 8_000L, "field failure was a 45 s stall; the ceiling is pinned at 8 s")`
   وهذا مقصود من PR-003: كان السقف سابقاً **45 ثانية** فأدى إلى `GROQ: no response within 45000ms`
   (شكوى سابقة موثّقة في `CloudflareGatewayCheck.kt:149–156` و`AiRoutingGateway.kt:625–634`)، فقُلِب
   الاتجاه إلى 8 ثوانٍ. **الدرس المكتوب في الملف صحيح في اتجاهه، وخاطئ في مقداره**: القاعدة الصحيحة هي
   «السقف ≥ مهلة نقل المزوّد» عند المزوّد الأول، و«السقف ≤ وعد الشاشة» عند المزوّدين الاحتياطيين.
3. **النطاق المسموح أصلاً يسمح بـ 15–20 ثانية**، ولا يمنعها إلا التثبيت الحرفي:
   `CloudflareGatewayCheck.kt:377–378` → `ceilingMs in 5_000..20_000 && ceilingMs < readMs`.
   أي أن الحل المطلوب **داخل النطاق المعتمد**، ويحتاج تعديل فحصَي التثبيت لا أكثر.

### ٢.٥ الدليل القاطع: 8000 أصغر من زمن استجابة بوابتنا

من تشغيلات النشر الحقيقية (سجلات `Capture live evidence`):

| التشغيل | استجابات البوابة الرسمية |
|---|---|
| `50507559098` | `200 in 12911 ms` · `200 in 11352 ms` · `200 in 11393 ms` |
| `50509118318` | نفس السلوك (6/6 مسبارات) |

`Llama 3.3 70B` على هذه البوابة يجيب في **11–13 ثانية**. السقف 8 ثوانٍ يقطع **كل** إجابة سليمة.
ولهذا لا يفوز المزوّد الأول أبداً، بغضّ النظر عن الحصة.

---

## ٣. تحليل السبب الجذري — كيف تحوّل `4006` إلى `GROQ: 8000ms`

### ٣.١ التسلسل بالمللي ثانية (إعادة بناء من الشيفرة)

```
t=0        HospitalAssistantGateway.answer() يبدأ؛ القسم 1 محلي (كبسولات/Harrison) — ينجح فوراً
t≈0        المزوّد ① CloudflareWorkersAiProvider.generate() → POST https://ai.alanharhospital.com/v1/chat/completions
t≈1–2s     البوابة ترد 502 بجسم يحمل: 4006 … daily free allocation of 10,000 neurons
           CloudflareWorkersAiProvider.kt:154–155  →  GatewayFailureText.explain() يترجمها إلى العربية
           →  error(جملة الحصة)  →  Result.failure
t≈2s       AiRoutingGateway.kt:427  lastFailure = "CLOUDFLARE: IllegalStateException: حصة الاستدلال …"
t≈2s       الحلقة **تكمل** إلى المزوّد ② (لا انقطاع، لا إعادة محاولة، لا سؤال)
t≈2s       GroqChatProvider: مفتاح موجود (وإلا لظهر "Groq: no key available." خلال مللي ثانية)
           → POST https://api.groq.com/openai/v1/chat/completions  (7s connect / 12s read)
t≈10s      withTimeoutOrNull(8_000) يعيد null؛ tierError == null
           → shortFailure(GROQ, null) = "GROQ: no response within 8000ms"   ← :514
           → lastFailure يُستبدل  ← :482   (سبب Cloudflare الحقيقي يُفقد هنا)
t≈10s      TwoTierClinicalFormatter.compose(analysis = null, failureDetail = "GROQ: no response within 8000ms")
           → القسم 2 = "The AI provider call failed.\nReason: GROQ: no response within 8000ms"
```

### ٣.٢ لماذا «رُوّت» إلى Groq أصلاً

لأن الحلقة تُعامِل **كل** فشل بالطريقة نفسها: 401، 429، 503، مهلة، جسم فارغ، **وحصة مستنفدة** — كلها
«انتقل للتالي» (`AiRoutingGateway.kt:405–408` تعليقاً، و`:409–428` تنفيذاً). وهذا سلوك صحيح لمزوّد
احتياطي، وخاطئ لحالة `4006`: الحصة المستنفدة **لا تُصلَح بمزوّد آخر**، بل تُصلَح بانتظار أو بخطة مدفوعة —
وقد يكون المزوّد الآخر أسوأ (وهو كذلك هنا: Groq على 4G اليمن).

### ٣.٣ لماذا لم يستجب Groq في 8 ثوانٍ؟ (مرتّباً بالأثر، مع ما يمكن إثباته وما لا يمكن)

| # | الاحتمال | الحكم | الدليل |
|---|---|---|---|
| ١ | **السقف يسبق النقل** | **مؤكَّد** | السقف 8,000 < connect 7,000 + read 12,000 (`HospitalCredentials.kt:42–43`). في أي شبكة، وصل Groq إلى القراءة يعني أن 8 ثوانٍ مرّت قبل أن يملك النقل فرصته الكاملة |
| ٢ | **زمن 4G + TLS + توليد 900 توكن** | **مؤكَّد كسبب كافٍ** | `GroqChatProvider.buildPayload` يطلب `max_tokens = 900` من `llama-3.3-70b-versatile`؛ جيل بهذا الحجم يستغرق عادة 2–10 ثوانٍ بعد handshake. الحساب وحده يتجاوز 8 ثوانٍ على شبكة متوسطة |
| ٣ | **حجب أو تقييد من مزوّد الشبكة** | **غير مؤكَّد** | الحجب يظهر عادة كـ`ConnectException`/`UnknownHostException`/`SocketTimeoutException` **أثناء الاتصال**، أو `429` من Groq. النص المرئي هو **قطع بمهلة العميل** (`error == null`)، وهذا يعني أن الطلب خرج ولم تكتمل الإجابة. لا يمكنني اختبار شبكة يمن موبايل من هذه البيئة، ولن أدّعي ذلك |
| ٤ | **مفتاح مرفوض** | **مستبعَد** | 401 يعطي نصاً مختلفاً: `GROQ: HttpURLConnection: Groq HTTP 401: …` (`GroqChatProvider.kt:55–57`) |
| ٥ | **لا يوجد مفتاح** | **مستبعَد** | يُرجع فوراً `Groq: no key available.` (`GroqChatProvider.kt:33–36`) |

### ٣.٤ نتيجة جانبية مهمة: تفسير `4006` الذي أُضيف في PR-013 **لا يصل إلى الطبيب في هذه الحالة**

`GatewayFailureText` (المضافة في PR-013) يترجم الحصة إلى جملة عربية واضحة، لكن `lastFailure` **متغيّر
واحد يُكتب فوقه في كل دورة** (`:427` ثم `:482`). فعند فشل المزوّد الثاني، يُستبدل سبب المزوّد الأول —
وهو السبب الحقيقي — بسطر Groq. النتيجة: الطبيب يقرأ سبب المزوّد الأخير ويظن أنه الجذر.
**هذا خلل تشخيصي مستقل عن المهلة**، ويستحق فصله: يجب أن يعرض القسم 2 **سلسلة الأسباب** لا آخرها فقط.

### ٣.٥ المفارقة الداخلية: نفس البوابة، ميزانيتان

| المسار | ميزانية مزوّد Cloudflare |
|---|---|
| المساعد («القحوي») | **8,000 ms** (`AiRoutingGateway.kt:645`) |
| محلّل الحالات (`AiCaseFailoverOrchestrator`) | **40,000 ms** (`AiCaseTierPlan.kt:69` `CLOUDFLARE_TIER_TIMEOUT_MS`) |

المسار الثاني أثبت أن 40 ثانية هي الميزانية المعقولة لنفس البوابة. المسار الأول يقطعها في 8.

---

## ٤. الحل المعماري المقترح (بلا تنفيذ في هذا التقرير)

### ٤.١ السؤال المركزي: هل يبقى Groq في العميل؟

**التوصية: لا. تُنقل كل مزوّدات الطرف الثالث إلى الخادم، ويبقى العميل على قناة واحدة.**

| | الحالي (مزوّدون في العميل) | المقترح (البوابة موزّع وحيد) |
|---|---|---|
| المفاتيح | مفتاح Groq على كل جهاز (`AiKeyVault`) | سرّ واحد على الـWorker (`env.GROQ_API_KEY` / `env.GEMINI_API_KEY`) |
| سطح الهجوم | مفتاح قابل للسحب من جهاز مؤمَّن بواسطة الأدمن | لا مفتاح على أي جهاز |
| الاتساق | ترتيب المزوّدين يتغيّر بإصدار التطبيق | الترتيب يُغيَّر بنشر واحد، بلا تحديث APK |
| المراقبة | سجلات متفرّقة على الأجهزة | سجل واحد في الـWorker (`master_synthesis` + مزوّد فعلي) |
| WAF/التحدي | Groq لا يمرّ به | كل شيء خلف نطاق واحد |
| الكلفة | صفر | نشر Worker + أسرار + مهلة أطول من Worker |

**قيد واقعي يجب قوله:** Cloudflare Workers في الخطة المجانية تحدّ زمن التنفيذ بـ CPU time، ومهلة
`env.AI` عندنا 38 ثانية؛ استدعاء مزوّد خارجي متزامن داخل Worker يحتاج `fetch` بمهلة أقل من مهلة العامل،
ويحتاج خطة مدفوعة إن أردنا مهلة 40 ثانية. هذا سطر تكلفة، لا سطر كود.

### ٤.٢ إن بقي Groq في العميل (حل مرحلي بلا لمس الخادم)

هذا الحل لا يعالج المبدأ، لكنه يعالج العَرَض في نفس اليوم:

1. **السقف يصبح دالة على المزوّد، لا رقماً واحداً للجميع.** المزوّد الأول يجب أن يملك ميزانية قراءته
   الحقيقية، والاحتياطي يجب أن يملك ميزانية ≥ نقله الخاص.
2. **قاعدة ثابتة تُختبر:** `tierCeiling ≥ providerConnect + providerRead` للمزوّد الأول،
   و`tierCeiling ≥ providerRead` للاحتياطي، و`Σ tierCeilings ≤ 40,000` (وعد الشاشة).
3. **`4006` لا يُتعامل كفشل مزوّد عادي:** لا معنى لتجربة Groq بعد «الحصة مستنفدة»؛ الأصح إظهار جملة
   الحصة العربية فوراً مع عرض الإجابة المحلية، بدل إحراق 8–18 ثانية على مزوّد ثانٍ محكوم عليه.
4. **القسم 2 يعرض سلسلة الأسباب** لا آخرها: `CLOUDFLARE: حصة مستنفدة (4006) → GROQ: انتهت المهلة`.

### ٤.٣ الميزانيات المقترحة (أرقام محدّدة وقابلة للاختبار)

| الطبقة | connect | read | tier ceiling | الأساس |
|---|---|---|---|---|
| Cloudflare (ضيف رسمي) | 10,000 | **40,000** (بلا تغيير) | **20,000** | المرصود 11–13 ث × هامش ≈1.5؛ 20 ث داخل النطاق المسموح 5–20 |
| Groq (احتياطي) | 7,000 | **15,000** | **18,000** | يغطي 7 ث اتصال + 8–15 ث توليد على 4G |
| المجموع قبل الطابور المحلي | — | — | **≤ 38,000** | أقل من وعد الشاشة 40 ث وأقل من مهلة الـWorker 38 ث |
| الطابور المحلي | — | فوري | — | لا شبكة، لا يفشل |

**ملاحظة صادقة:** 20 ثانية للـCloudflare تعني أن أسوأ حالة ظهور للإجابة قد تبلغ ~20 ثانية قبل الانتقال.
هذا **أفضل** من الحالة الحالية التي لا تعطي المزوّد الأول فرصة أصلاً — لكنه ليس مثالياً، وهو الثمن
المباشر لإبقاء المزوّدين في العميل.

### ٤.٤ الحجم وRoom

* **Room:** لا تغيير. `JournalDatabase.kt` يبقى `version = 3`؛ لا جدول جديد ولا عمود جديد في هذا الإصلاح.
* **الحجم:** الإصلاح كله ثوابت + حذف اعتماد شبكي لاحقاً. لا اعتمادية Gradle جديدة (`HttpURLConnection`
  و`org.json` موجودان على المنصّة) ⇒ الحجم لا يتغيّر جوهرياً. المرصود حالياً **35,768,615 بايت** من سقف
  **38,000,000** ⇒ هامش **2,231,385 بايت**.

### ٤.٥ ما يجب أن يتغيّر في حزم التحقق عند التنفيذ (وليس الآن)

| الفحص الحالي | المطلوب |
|---|---|
| `AssistantScreenContractCheck.kt:119` `ceiling == 8_000L` | يصبح `ceiling in 15_000..20_000` + شرط `ceiling ≥ transport read` |
| `CloudflareGatewayCheck.kt:266–268` `cf.ceiling.is.8s` | يُستبدل بـ`cf.ceiling.covers.transport` |
| `CloudflareGatewayCheck.kt:377` `ceilingWithinScreenPromise` | يبقى، ويُضاف إليه `Σ ≤ 40_000` |
| — | **فحص جديد**: المزوّد الأول يملك ميزانية ≥ مجموعه `connect+read` (يمنع تكرار هذا العطل) |
| — | **فحص جديد**: القسم 2 يسرد كل أسباب الفشل، لا آخرها |

---

## ٥. نتائج جانبية اكتُشفت أثناء التتبع (مستقلة عن المهلة)

1. **`workers.dev` ما زال في بيانات المزوّد ويظهر في الواجهة.**
   `AiProviderModels.kt:38` → `baseUrl = "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/"`،
   ويُعرض حرفياً في شاشة الإعدادات (`AiProviderSettingsSection.kt:195–200`)، ويُستخدم في
   `GeminiScientificAssistant.kt:882` (`"${config.providerId.baseUrl}/chat/completions"`). أي أن مسار
   «محلّل الحالات» يمكن أن يخاطب الـWorker hostname مباشرة — مخالف لقاعدة PR-007. مسار المساعد نفسه
   سليم (`CloudflareWorkersAiProvider.kt:256` = النطاق الرسمي).
2. **`withTimeoutOrNull` لا يقطع مقبساً محجوباً.** الكوروتين يُلغى عند 8 ث، لكن `HttpURLConnection` داخل
   `Dispatchers.IO` يكمل القراءة حتى `readTimeout` (12 ث لـGroq). النتيجة: الشاشة تقول «انتهى» بينما
   الاتصال ما زال حياً، وفي أسئلة متتابعة تتراكم خيوط مشغولة.
3. **`GroqChatProvider` يحمل قيماً افتراضية مضلّلة** (8,000/8,000) لا تُستخدم في الإنتاج (7,000/12,000).
   من يقرأ الملف وحده يستنتج استنتاجاً خاطئاً — وهذا حدث فعلاً أثناء هذا التشخيص.
4. **الشارة (badge) تعتمد على آخر سبب**؛ ولأن `lastFailure` يصبح سطر Groq،
   `gatewayFailureCause()` (`AiRoutingGateway.kt:211–217`) يعيد `null`، فتظهر الشارة حمراء بلا سبب قابل
   للاقتباس رغم أن البوابة قالت سببها بوضوح (`4006`).

---

## ٦. ما لم يُثبت في هذا التقرير

* **سلوك شبكة يمن موبايل مع `api.groq.com`.** لا شبكة في بيئة التحليل. كل ما قيل عن 4G هو حساب زمني
  واحتمال مرجَّح، وليس قياساً.
* **هل الحصة المجانية لـWorkers AI ستتجدد اليوم أم لا.** الحالة المرصودة `4006` تقول «استُهلكت الحصة
  اليومية»؛ التجديد تلقائي عند منتصف الليل UTC.
* **قياس زمن Cloudflare من جهاز يمني.** الأرقام المستشهد بها (11–13 ث) من مشغّل GitHub في مركز بيانات
  أوروبي/أمريكي، وهي **أقل** من المتوقع على 4G، فالمشكلة على الأجهزة أسوأ لا أفضل.

---

## ٧. خلاصة تنفيذية

| السؤال | الجواب |
|---|---|
| أين توجد السلسلة؟ | **في العميل**: Cloudflare → Groq → الطابور المحلي. الخادم مزوّد واحد بلا failover |
| أين الـ8000ms؟ | `AiRoutingGateway.kt:645`، يُطبَّق في `:411`/`:458`، ويُصاغ في `:514` |
| هل هو OkHttp؟ | لا. `HttpURLConnection` بمهل 10/40 (Cloudflare) و7/12 (Groq) |
| هل هو الخادم؟ | لا. مهلة العامل 38,000 (`gateway.js:113`) |
| لماذا رُوّت إلى Groq؟ | لأن `4006` يُعامَل كأي فشل مزوّد، والحلقة تنتقل تلقائياً |
| لماذا فشل Groq؟ | لأن السقف 8 ث يقطع قبل أن تكتمل قراءته (12 ث) وقبل جيل 900 توكن على 4G |
| لماذا رفع المهلة سابقاً لم يثمر؟ | الرقم في طبقة السقف لا في طبقة النقل، ومُثبَّت بفحصين يسقطان البوابة عند تغييره |
| ما الحل؟ | نقل المزوّدين إلى الخادم (المبدأ) + ميزانيات 20/18 ث و`Σ ≤ 38 ث` (المرحلي) |
| Room والحجم؟ | `version = 3` بلا تغيير · 35.77 MB من 38.00 MB |

**لم يُعدَّل أي ملف شيفرة في هذا التشخيص.** التغييرات الموصى بها تحتاج موافقة صريحة قبل التنفيذ، لأنها
تلمس ثوابت مثبّتة ببوابة تحقق وسلوكاً عولج مرتين في الماضي (45 ث ثم 8 ث).
