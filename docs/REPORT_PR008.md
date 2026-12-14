# PR-008 — الـWorker يتعلّم المسارَين اللذين يناديهما التطبيق

**السبب:** مسبار `--verify` (PR-007) على شبكة تصل النطاق أعطى `GET /health → 200` ✅، ومعها:

| الطلب | الرد | التفسير |
|---|---|---|
| `GET /health` | 200 | الاستثناء يعمل، `available:true` |
| `GET /v1/chat/completions` | 404 | المسار غير معرَّف في الـWorker |
| `GET /capsules/malaria` | 404 | المسار غير منفَّذ |
| `POST /v1/chat/completions` | **405** | `gateway.js:1846` — رسالتنا نفسها |

أي أن المساعد في الجهاز كان سيصطدم بـ405 عند المحادثة و404 عند الكبسولة، لا لأن الشبكة معطوبة بل لأن
البوابة لا تعرف المسارين. اخترتَ: **العقدان معاً** — يبقى `/` و`/ask` و`/api` كما هي، ويُضاف ما يناديه التطبيق.

## ١. ما تغيّر

### `cloudflare-worker/src/gateway.js`

```
POST /v1/chat/completions        (و /chat/completions بلا /v1 — خطأ تكوين شائع في base URL)
GET  /capsules/{disease_key}
POST / , /api , /ask             بلا تغيير — التوافق الخلفي شرط لا مجاملة
```

- `handleAsk` فُصلت إلى نواة واحدة `answerQuestion(request, opts, shape)`: نفس السؤال ونفس
  `buildPrompt` وسياق الملفات وحاجز البنية وكاشف الاقتطاع. الفرق في **المغلّف فقط**.
- `openAiCompletion()` يبني `{id, object:"chat.completion", created, model, choices[0].message.content,
  usage}` ويُبقي `response` و`status` بجانبها، فالقارئ القديم يقرأ نفس الجواب.
- `openAiError()` يُصدر `error:{message,type,code}` **و** `response` بالرسالة نفسها.
- `usage` تقديري ومعلَّم: `estimated: true` — أربعة محارف/توكن (قاعدة إنجليزية)، والعربية تقارب
  محرفين/توكن، فالتقدير يُبلِغ بأقل من الواقع، وهو الاتجاه الآمن لأي حصّة.
- `handleCapsule()` يفصل أربع حالات كانت كلها 404:

| الحالة | الرمز | لماذا |
|---|---|---|
| مفتاح مفقود | 400 `capsule_key_missing` | `/capsules` بلا مفتاح خطأ صياغة، لا «مسار مجهول» |
| مفتاح غير صالح | 400 `capsule_key_invalid` | حماية من `../` قبل لمس المخزن (مُثبَت باختبار) |
| مخزن غير مربوط | 503 `capsule_store_unbound` | «لم تُرفع بيانات بعد» ليست «المرض غير موجود» |
| مفتاح غير موجود | 404 `capsule_not_found` | المخزن مربوط والمفتاح غائب فعلاً |
| موجود | 200 | يُخدَم كما خُزِّن، بايتاً ببايت |

### `cloudflare-worker/src/worker.js` و`wrangler.toml`

`capsules: env && env.CAPSULES` يُمرَّر للبوابة. ربط KV **معلَّق بتعليق مقصود** في `wrangler.toml`:
ربطٌ إلى namespace غير موجود يُفشِل `wrangler deploy` كلّه — أي يُسقِط مسار المحادثة معه. يُفعَّل بعد
إنشاء الـnamespace ورفع المفاتيح (الخطوات في التعليق نفسه).

## ٢. ما يمنع التراجع

| الطبقة | العدد | المكان |
|---|---|---|
| ٦٦ فحصاً سريرياً/مغلّفاً موجوداً | بقيت كما هي | `cloudflare-worker/verify-gateway.mjs` |
| +١٣ فحصاً للمسارين | **٧٩** | نفس الملف: المغلّف، `usage`, `{prompt}` على باب OpenAI، 400/503، `/ask` و`/` و`/api`، الكبسولات الخمس، CORS، 404/405 |
| مسبار حيّ | — | `smoke-live.mjs`: `POST /v1/chat/completions` و`GET /capsules/{key}` |
| انحراف عقد التطبيق↔الـWorker | ١٠ تأكيدات | `verification/CloudflareGatewayCheck.kt`: المسار المشتق من ثوابت التطبيق يجب أن يكون **نصّاً** في جدول مسارات البوابة |
| البوابة داخل البوّابة المحلية | — | `verification/run_all_checks.sh` صار يشغّل `verify-gateway.mjs` (بلا node: SKIP صريح لا نجاح كاذب) |

## ٣. التحقق المنفَّذ

```
$ ./verification/run_all_checks.sh
  CLOUDFLARE     CLOUDFLARE GATEWAY CHECKS PASSED
  GATE-HASHES    14/14 OK
  WORKER-GATEWAY GATEWAY VERIFY PASSED (79 passed, 0 failed)
ALL VERIFICATION SUITES PASSED
```

- `docs/gate_hashes.txt` بلا مساس: الملفات المحمية أربعة عشر، والـWorker ليس منها، والبوابة لم تُعدَّل.
- Room v3 بلا مساس، وحجم APK لم يتغيّر بهذا الـPR (لا ملف داخل `app/` تغيّر).

## ٤. حدود معلومة

1. **الحالة الحيّة تتغيّر بالنشر لا بالـcommit.** حتى ينتهي `Deploy Clinical Gateway` يبقى
   `POST /v1/chat/completions → 405` على النطاق. هذا الـPR يجعل النشر ممكناً وذا معنى.
2. **`usage` تقديري** ومعلَّم بذلك؛ لا يُدّعى عدّ دقيق.
3. **الكبسولات 503 حتى تربط KV** — قرار متعمّد بدل 404 صامت، ومكتوب في جسم الرد مع `hint`.
4. بوابة الرحلة الكاملة (التطبيق ← النطاق ← الـWorker) تُثبَت بعد النشر بمسبار `--verify`:
   الصفّ المطلوب `POST /v1/chat/completions → 200` بجسم يحوي الجواب.

---

## ٥. الدليل الحيّ بعد النشر (بعد كل ما سبق)

**النشر:** `Deploy Clinical Gateway` → run `49190387880` ✅ — `npm ci` → ٧٩ فحصاً + ١١ فحص runtime →
`wrangler deploy` → مسبار حيّ. `DEPLOYED https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev`
(الحساب `b60aac30…`، والتوكن ٥٣ محرفاً لم تُطبَع قيمته).

**المسبار الحيّ للـWorker:** `LIVE GATEWAY PASSED — 4/4 probes`، ومنه إجابات حقيقية:
ملاريا 3283 محرفاً · تهوية 7148 · ما قبل الإرجاج 3853 (`MgSO₄ 4 غم ثم 1 غم/ساعة`) · RSBI 3637.

**ثم `--verify` على النطاق الرسمي** (run `49190739770`، mode=verify، بلا توكن):

| # | الطلب على `ai.alanharhospital.com` | الرد | الحكم |
|---|---|---|---|
| ١ | `GET /health` | **200** | `status:"ok"`, `available:true` |
| ٢ | `GET /v1/chat/completions` | 404 | مقبول — المسار للـPOST |
| ٣ | `GET /capsules/malaria` | **503** `capsule_store_unbound` | المسار حيّ، المخزن غير مربوط (متوقَّع) |
| ٤ | `POST /v1/chat/completions` | **200** | `object:"chat.completion"` والجواب يحوي **2.4** |

```
POST https://ai.alanharhospital.com/v1/chat/completions -> 200
body: {"id":"chatcmpl-tq0gxq-10","object":"chat.completion", … "choices":[{"index":0,
       "message":{"role":"assistant","content":"[القسم الأول: التقييم السريري…]\n\n2.4\n\n…"}}]}
```

هذا هو معيار PR-003 بالنصّ: **403 ← 200 مع 2.4** — لكنه الآن يمرّ عبر البوابة كاملة (WAF + Worker + نموذج)،
لا عبر صفحة تحدٍّ.

## ٦. ما بقي لك (خطوتان)

1. `Settings → Secrets and variables → Actions → Variables` → `WAF_DOMAIN_EXEMPT = true`
   صار صحيحاً الآن: `/health` يردّ 200، فيصبح `probe-official-domain` قاتلاً كما صُمِّم.
2. إن أردت الكبسولات فعلياً: أنشئ namespace، ارفع المفاتيح السبعة، أزل التعليق عن `[[kv_namespaces]]`
   في `wrangler.toml`، ثم `Deploy Clinical Gateway`. حتى ذلك الحين 503 الواضح هو الجواب الصحيح —
   وليس 404 صامتاً.
