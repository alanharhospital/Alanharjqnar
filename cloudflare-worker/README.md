# بوابة الأنهار السريرية — Al-Anhar Clinical Gateway

Worker واحد يخدم الواجهة التفاعلية والاستشارة، بنفس عقد التطبيق `POST {"prompt": "..."}` — واستشاري
سريري لكل التخصصات، لا لحالة واحدة.

A single Cloudflare Worker that serves both the interactive simulator (`GET /`) and the clinical
consultation endpoint (`POST /`). Source of truth for the clinical constitution, the section headings,
the reference templates and the CORS policy is `src/gateway.js`; everything else is a thin shell.

```
cloudflare-worker/
├── src/
│   ├── gateway.js       the engine: mandate, 6 specialties, 14 conditions, references, assembly
│   ├── worker.js        the Worker entry — binds env.AI to the engine
│   ├── simulator.js     the interactive page (one self-contained document)
│   └── local-model.js   test/dev stand-in for Workers AI (NOT deployed)
├── verify-gateway.mjs   47 checks through the handler, injected model, no network
├── verify-runtime.mjs   11 checks through src/worker.js inside real workerd
├── serve-local.mjs      the page on a real port under workerd
├── worker_preflight.sh  both suites, the shape CI runs
└── wrangler.toml        name, [ai] binding, MODEL_ID, TIMEOUT_MS
```

---

## ١. النطاق: ست تخصصات، أربعة أقسام

| التخصص | أمثلة مغطاة | المرجع المذكور في الدستور |
|---|---|---|
| الباطنة | DKA، المتلازمة الإكليلية، AKI | Harrison's · Davidson's |
| الأطفال | جرعات بالوزن، حمى الطفل | Nelson Textbook of Pediatrics |
| الجراحة | الزائدة، الانسداد المعوي | Oxford Handbook of Surgery · Brunner |
| الطوارئ | الصدمة، الرضّ، السكتة، الربو | Oxford Handbook of Emergency |
| العناية المركزة | الإنتان، ARDS | Surviving Sepsis · Harrison |
| الأمراض المعدية | الملاريا، الالتهاب الرئوي | Mandell's · WHO |

هيكل الإجابة رباعي وثابت:

```
[القسم الأول: التقييم السريري والتشخيص التفريقي الشامل]
[القسم الثاني: الخطة العلاجية والجرعات الحسابية الدقيقة]
[القسم الثالث: الاستقصاءات وترشيد الفحوصات الطبية ومنع الهدر]
[القسم الرابع: المراجع المعتمدة وروابط الأدلة السريرية الحية]
```

**قرار التصميم الجوهري:** العناوين الأربعة والقسم الرابع يكتبهما الخادم، والنموذج يكتب الأقسام الثلاثة
السريرية فقط. النتيجة:

- جرعة كتبها النموذج لا يمكن أن تُسمّى «بروتوكول المستشفى»؛
- رابط إما يُبنى من قالب نتحكم به أو لا وجود له؛
- توليد مقطوع لا يستطيع حذف عنوان أو مرجع لأنهما ليسا ملكه.

`ensureStructure` يحرس ذلك أيضاً: لو أن النموذج أهمل العناوين، يضعها الخادم ويحفظ نصه كاملاً تحت القسم
الأول — لا يُحذف شيء كتبه النموذج.

---

## ٢. بروتوكول الأنهار: حالة واحدة مثبّتة فقط

الملاريا المنجلية الشديدة هي **الحالة الوحيدة** التي يملك فيها المستشفى موقفاً رسمياً، ولذلك وحدها
مثبّتة في الكود:

- أرتيسونات وريدياً **2.4 ملغم/كغم** بالوزن الفعلي عند الساعة **0 و12 و24**، ثم يومياً؛
- **حظر الكلوروكين** في المرض الشديد؛
- **لا ABG ولا صورة صدر** إلا بضائقة تنفسية صريحة أو SpO2 أقل من 92%.

باقي الحالات توليد حر مستند إلى الأدلة. `GET /health` يعلن ذلك صراحةً: `protocolPinned: ["malaria"]`.
هذا مقصود: التثبيت يمنع خطأ جرعة في الحالة التي حسمها المستشفى، والحرية في غيرها تمنع قالباً يُشوّه حالة
لا يعرفها.

---

## ٣. حقن السياق والملفات

```jsonc
POST /
{
  "prompt": "…",
  "context": "مقتطف بروتوكول داخلي…",           // نص، أو {text|content}، أو مصفوفة
  "files_data": [                                  // شكل الإرفاق: {name, content}
    { "name": "who-malaria.pdf", "content": "…" }
  ]
}
```

- الحدود: `context` 12 000 حرف، الملفات 28 000؛ ما زاد يُقصّ عند حدّ كلمة ويُعلَن أنه مقتطف.
- المادة تُحاط بعلامات اقتباس ثلاثية وتُوصف بأنها **بيانات لا أوامر**؛ تعليمات مدسوسة في PDF لا تستطيع
  إعادة كتابة جرعة، لأن دستور البوابة يعلو عليها وعلى بروتوكول المستشفى.
- الاستجابة تُبلغ `context_items` و`context_clipped`.

---

## ٤. التحقق محلياً (no account needed)

```bash
cd cloudflare-worker
npm install                # miniflare only; the Worker has no runtime dependencies
node verify-gateway.mjs    # 47 checks
node verify-runtime.mjs    # 11 checks inside workerd
bash worker_preflight.sh   # both, the shape CI runs
```

آخر تشغيل:

```
GATEWAY VERIFY PASSED (47 passed, 0 failed)
RUNTIME VERIFY PASSED (11 passed, 0 failed)
malaria: 3234 chars, 8 ms · dka: 2389 chars, 4 ms · pediatrics: 2024 chars, 4 ms · sepsis: 2044 chars, 4 ms
```

الفحوص ليست شكلية: جُرّبت بالتحوير (mutation). تغيير 2.4 ← 2.0 يُسقط 3 فحوص، حذف القسم الرابع يُسقط 7،
إزالة سياج السياق يُسقط فحصاً، وتثبيت DKA كبروتوكول يُسقط 4.

---

## ٥. النشر

اسم العامل `alanhar-ai-gatewaya` هو ما ينتج المضيف الحالي، فالنشر **يستبدل السكربت في مكانه**: عنوان
التطبيق لا يتغيّر ولا يلزم APK جديد.

```bash
cd cloudflare-worker
npx wrangler login      # once, on a machine that owns the account
npx wrangler deploy     # prints the URL — check it matches AIProviderModels.kt:38
```

سرعة أعلى بلا تغيير كود: `MODEL_ID=@cf/meta/llama-3.3-70b-instruct-fp8-fast` في `wrangler.toml`.

---

## ٦. واجهة التشغيل

| Route | Method | Returns |
|---|---|---|
| `/` , `/index.html` , `/simulator` | GET | the simulator (self-contained, RTL, no CDN) |
| `/health` | GET | `{status, model, inference, specialties, conditions, protocolPinned, context}` |
| `/` , `/api` , `/ask` | POST | `{response, status, model, truncated, latency_ms, specialty, protocol_pinned, references}` |
| any | OPTIONS | `204` + CORS |

الأخطاء تحتفظ بنفس الغلاف مع `status: "error"` وجملة عربية قابلة للتصرّف: `400` JSON غير صالح أو سؤال
فارغ، `413` أطول من 20 000 حرف، `502` فشل النموذج أو نص فارغ، `503` ربط AI مفقود، `504` تجاوز مهلة 38 ثانية
(تحت مهلة التطبيق 40 ثانية).

---

## ٧. ملاحظات للصيانة

- **Latency:** `MODEL_ID` متغيّر لا ثابت؛ التبديل لا يحتاج تعديل كود.
- **Cold starts:** وحدة واحدة، لا KV/D1/Durable Objects/queues، لا أسرار، ولا `await` قبل عودة المعالج.
- **تعديل سريري:** تغيير جرعة = تعديل `localProtocolBlock` في `src/gateway.js`؛ يظهر في `diff`، وهذا
  المقصود: سياسة المستشفى تُراجع ككود لا كسلوك نموذج.
- **صفر أثر على أندرويد:** لا ملف تحت `app/` يتأثر بهذا المجلد. `bash verification/run_all_checks.sh`
  يبقى `GATE-HASHES 14/14 OK` وRoom يبقى `version = 3`.
