# تقرير التشريح الجنائي — المساعد القحوي ومسار Cloudflare

**آخر التزام:** `3719453` · **بناء الـAPK:** تشغيل `48951246078` ✅ · **الـAPK:** 35,381,710 بايت
**الهاش:** 14/14 · **Room:** v3 · **البوابة الحيّة:** 4/4 فحوص

---

## ١. خريطة الملفات — النتائج الفعلية للأمر الأول

| الملف | الحجم | الدور |
|---|---|---|
| `data/remote/ai/AiRoutingGateway.kt` | 47,288 B | العقد، البوابة الفعلية `HospitalAssistantGateway`، القسمان، **مقسّم الأقسام** |
| `data/remote/ai/CloudflareWorkersAiProvider.kt` | 9,520 B | **النقل الفعلي** إلى Cloudflare (HttpURLConnection + org.json) |
| `data/remote/ai/AssistantProviderChain.kt` | 3,760 B | ترتيب الطبقات: Cloudflare ← Groq |
| `ui/components/AlQahwiAssistantSection.kt` | 40,673 B | **شاشة المساعد** (Compose) — الشارة، الإدخال، بطاقة الإجابة |
| `data/repository/GeminiScientificAssistant.kt` | 92,276 B | محلّل الحالات — ملف **محمي بالبصمة** |
| `data/remote/ai/AssistantGroundingEnvelope.kt` | 20,597 B | بناء الـprompt وسياج المصادر |

---

## ٢. الرابط ومحددات الاتصال

```
DEFAULT_ENDPOINT = "https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/"
AiProviderModels.kt: baseUrl = نفس الرابط (وصف المزوّد)
CloudflareWorkersAiProvider: POST · connect 10s · read 40s
  Content-Type: application/json; charset=utf-8
  Accept: application/json
```

---

## ٣. تشريح الحمولة

**الصادر:** `{"prompt": "<systemContract>\n\n<groundedPrompt>"}` — حقل واحد فقط. عقد النظام
يُدمج في الـprompt لأنه كان الـWorker يقرأ `prompt` وحده.

**الوارد** — `extractText` يقبل خمسة أشكال بالترتيب:
`response` ← `choices[0].message.content` ← `result.response` ← `result` (نصّي) ← `text`/`output`.

---

## ٤. 🔴 لماذا تظهر الرسالة الحمراء — السلسلة الكاملة

```
ask() → HospitalAssistantGateway.answer()
   ├─ probePrimaryGateway()  ← ٣ ثوانٍ، عند فتح التبويب
   └─ for (provider in [Cloudflare, Groq])          ← ترتيب AssistantProviderChain
        └─ withTimeoutOrNull(45_000) { provider.generate(...) }
             ├─ HTTP 2xx ونصّ → NETWORK_AI → 🟢
             └─ فشل/مهلة/نصّ فارغ → lastFailure = shortFailure(...)  (يُعامَل كخطأ شبكة)
   → كل الطبقات فشلت → GroundedAnswer(OFFLINE_GROUNDED)
   → AssistantEngineStatus.from(answer) = UNREACHABLE 🔴
   → الشارة: «تعذّر الوصول إلى Cloudflare Workers AI 🔴 — تحقّق من الشبكة»
```

**وأيضاً:** قبل أي سؤال، إذا فشل الفحص (`/health` غير قابل للوصول) ← 🔴 فوراً.

### الأسباب الفعلية الخمسة، مرتبة بالاحتمال المقيس

| # | السبب | الدليل |
|---|---|---|
| ١ | **لا شبكة** — والأرجح: بوابة فندق/واي فاي تحتاج تسجيل دخول تفوّض كل HTTPS | `ConnectException`/`SSLException` في `lastFailure` |
| ٢ | **مهلة التوليد** — إذا كان الجهاز على شبكة بطيئة | قياساتي: ٥٫٣–١٢٫٩ ثانية على شبكة سليمة؛ أسوأ على شبكة طبيب |
| ٣ | **200 وليس إكمالاً** — عنوان URL خاطئ يردّ HTML (صفحة المحاكي) | كان يُبلَّغ كخطأ شبكة، صُحِّح |
| ٤ | **Groq 401/429** يُكتب في «السبب» تحت عنوان Cloudflare | **هذا بالضبط ما أضلّ التشخيص**، صُحِّح |
| ٥ | **الفحص نفسه** يفشل بينما POST ينجح (نادر: مهلته ٣ ثوانٍ فقط) | يُصلح نفسه عند أول سؤال ناجح |

---

## ٥. ما أصلحه التشريح — ثلاثة عيوب حقيقية

### أ) عيب كنتُ أعلنت إصلاحه ولم يكن مُصلحاً — الأهم

في الردّ السابق قلت إن «الصندوق المقيّد» أُصلح بإضافة `splitGatewayAnswer()`. **هذا لم يكن صحيحاً
للمسار الحيّ.** أضفت الدالة إلى `AiRoutingGateway`، لكن `AlQahwiAssistantSection` ظلّ يستدعي
`split()` على مخرَج **الطرفية المحلية ذات القسمين**، ولم يمرّر إليه نصّ البوابة الرباعي أبداً. فالفرع
الجديد كان **كوداً ميتاً في المسار الحقيقي**، وبطاقة الإجابة ظلّت ترسم كتلة واحدة.

**الإصلاح:** ربط موقع العرض بالمقسّم + فاصل بين الأقسام + تلوين مميّز (١ معتمد أخضر · ٢–٣ تحليل رمادي ·
٤ مراجع أزرق داكن). اختبارات `CloudflareGatewayCheck` تثبت أن العائلتين تنقسمان.

### ب) «السبب» كان يمكن أن يكون سبب Groq تحت عنوان Cloudflare
سلسلة التتالي تسجّل **آخر** فشل (Groq)، فتعرضه الشارة تحت «Cloudflare unreachable». هذا يوجّه
المهندس إلى النظام الخطأ — وهو ما حدث أثناء هذا التشريح نفسه. أُضيف `gatewayFailureCause()`: لا
يُقتبس إلا سبب يبدأ بـ`CLOUDFLARE`، وأربعة اختبارات تحرس ذلك. **لم يتغيّر أي حكم** — الشارة تبقى
حمراء بنفس الشروط، لكنها تتوقّف عن ذكر مزوّد آخر.

### ج) خطأ «200 وليس إكمالاً» كان يُنسب للشبكة
رسالة «returned no usable text» تُقرأ كعيب شبكة. الحقيقة غالباً عدم تطابق نوع المحتوى. الرسالة الجديدة
تفرّق: HTML أُعيد (صفحة المحاكي) ← تحقّق من POST / و`Accept` · أو مغلّف غير معروف ← الحمولة ليست إكمالاً.

---

## ٦. حقيقة معمارية يجب أن تعرفها

**`CascadingAiRoutingGateway` مُعرَّف في الكود ولا يُنشأ في أي مكان في التطبيق.** البوابة الفعلية هي
`HospitalAssistantGateway` في `ClinicalIntelligenceScreen.kt:266`. الرمز الميت الذي يظهر في الإيداعات
ليس المسار الحيّ.

**والمسار الحيّ اليوم:** `CloudflareWorkersAiProvider` ← الـWorker ← Llama. أي أن التطبيق **يستخدم
البوابة التي بنيتها**. البوابة لا تُخرجه عن عمله.

---

## ٧. حرّاس سليمة

| الشرط | النتيجة |
|---|---|
| `GATE-HASHES` | ✅ 14/14 — صفر مساس |
| Room `version = 3` | ✅ |
| APK | ✅ 35,381,710 بايت = ٣٥٫٣٨ من ٣٨٫٠٠ |
| البوابة | ✅ 66/66 · 11/11 |
| حزمة التحقق | ✅ ALL VERIFICATION SUITES PASSED |
| بناء APK | ✅ تشغيل `48951246078` |

**ملاحظة على فشل البناء:** تشغيل `48950813329` سقط بـ**HTTP 429 من Maven Central** أثناء تنزيل
Robolectric. ليس من كودي — أعدت التشغيل فنجح. أذكره لأن الفشل العابر يبدو كفشل كود عند قراءة السجل.

---

## ٨. ما لم أستطع إثباته من هنا

- **السبب الحقيقي للرسالة الحمراء على جهازك بعينه** لا يمكن تحديده من الـsandbox: جهازي لا يصل إلى
  `workers.dev` أصلاً (انقطاع TLS)، وعامل Cloudflare الحيّ يعمل (٤/٤ فحوص على المشغّل). الحكم النهائي
  يحتاج **سطر السبب من الجهاز**: افتح تاب المساعد، وانسخ ما يظهر بعد «السبب:» في القسم الثاني، أو
  `adb logcat -s AssistantCascade`. السطر يبدأ باسم الطبقة (`CLOUDFLARE:` أو `GROQ:`)، وهذا يحدّد
  السبب من الخمسة أعلاه فوراً — وبعد التصحيح (ب) لن ترى سبب Groq تحت عنوان Cloudflare.

---

## سلسلة الالتزامات

```
3719453  fix(badge): only a Cloudflare cause may appear under a Cloudflare heading
b8d0307  fix(ui): route the server's four-section answers into the card's splitter
67e4283  (بداية هذا التشريح)
```
