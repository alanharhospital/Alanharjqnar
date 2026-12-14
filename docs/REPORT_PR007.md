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
