# استثناء النطاق `ai.alanharhospital.com` من تحدي Cloudflare

**PR-004 — المهمة الأولى.** هذا الملف يقول ما يجب أن يحدث بالضبط، وكيف يُثبت أنه حدث، وكيف يُتراجع عنه.
لم أستطع تنفيذه بنفسي: لا أملك وصولاً إلى لوحة Cloudflare في هذه الجلسة، ولا أقرأ أسرار الحساب. لذلك
سلّمتُ **الكتابة نفسها كأمر قابل للتشغيل والمراجعة** بدل تعليمات شفهية، وأبقيتُ الاختبار في مكان يقرأه
الجميع: `probe-official-domain` في `.github/workflows/main.yml`.

---

## ١. ما الذي يُستثنى بالضبط — ولماذا بهذا الضيق

القاعدة تستهدف **المضيف والمسارين** اللذين يستدعيهما التطبيق فقط:

```
(http.host eq "ai.alanharhospital.com" and
 (http.request.uri.path eq "/health" or http.request.uri.path eq "/ask" or starts_with(http.request.uri.path, "/v1/")))
```

| ما يُستثنى | لماذا |
|---|---|
| `/health` | فحص شارة البوابة يقرأ `status` و`available` من هذا المسار |
| `/v1/…` | مسار الاستشارة `POST /v1/chat/completions` |
| `/ask` | مسار البوابة والتطبيق بعد PR-017: `POST /ask` بجسم `{"question": "…"}` |

ولا شيء غير ذلك. **ليس** إيقاف «Under Attack Mode» للنطاق، و**ليس** صفحة كاملة، و**ليس** تعطيل
Bot Fight Mode. أصغر ثقب يكفي: المضيف نفسه، والمسارين نفسهما.

## ٢. الطريق الأول — سكربت (يُنفَّذ ويُراجَع ويُتراجَع)

```bash
export CLOUDFLARE_API_TOKEN=...        # Zone:Firewall Services:Edit  (+ Zone:Zone:Read)
node cloudflare/waf-exception.mjs --print    # القاعدة وحمولتها وأوامر curl — بلا توكن ولا شبكة
node cloudflare/waf-exception.mjs            # يعرض القواعد الموجودة والفرق، ويكتب لا شيء
node cloudflare/waf-exception.mjs --apply    # الكتابة الوحيدة
node cloudflare/waf-exception.mjs --verify   # فحص النطاق من هنا
node cloudflare/waf-exception.mjs --rollback --apply   # الحذف
```

من GitHub بلا حاسوب: **Actions → Cloudflare WAF exception (clinical gateway API) → Run workflow**،
و`mode` افتراضياً `dry-run`. هذا ليس ترفاً: `dry-run` يطبع الحمولة في ملخّص التشغيل، فتراجعها قبل أن
تكتب شيئاً في حسابك.

**على الصلاحيات:** رمزٌ بصلاحية `Read` يمرّ في كل `GET` ويفشل عند أول كتابة — وهي بالضبط اللحظة التي
تظن فيها أن الأمر نجح. يحتاج الرمز **Firewall Services: Edit**. رمز نشر الـWorker الحالي قد لا يملك صلاحية
المنطقة (zone)، ولهذا يقبل السكربت `CLOUDFLARE_WAF_TOKEN` منفصلاً ويسقط إلى `CLOUDFLARE_API_TOKEN`.

## ٣. الطريق الثاني — اللوحة، باليد

`alanharhospital.com` → **Security → WAF → Custom rules → Create rule**

| الحقل | القيمة |
|---|---|
| Rule name | `PR-004 exempt clinical gateway API` |
| Field / Operator / Value | `Hostname` `equals` `ai.alanharhospital.com` **and** `URI Path` `equals` `/health` |
| … أو للمسار الثاني | `URI Path` `starts with` `/v1/` |
| Action | **Skip** |
| Skip → | *All remaining custom rules* + *Managed rules* + *Super Bot Fight Mode* + *Security Level* + *Rate limiting* |

الحقول التي تُترك بلا تحديد في نافذة Skip هي عادةً سبب «طبّقتُ القاعدة وما زال 403»: تحدي Cloudflare
يُرفَع من منتجات مختلفة (WAF managed، Security Level، Bot Fight)، وتخطّي واحد منها لا يتخطّى البقية.

## ٤. الإثبات — سُلَّم لا عبارة واحدة

| الدرجة | الأمر | الشرط |
|---|---|---|
| ١. من الشبكة نفسها | `node cloudflare/waf-exception.mjs --verify` | `GET /health` → 200 وليس صفحة `Just a moment` |
| ٢. من GitHub | Actions → Run workflow، `mode: verify` | الصف نفسه يظهر ✅ في الملخص |
| ٣. من التطبيق | Actions → *Build & Publish Free APK* | صفّ `POST /v1/chat/completions` يتحول من `403` إلى `200` مع `2.4` |
| ٤. الحارس | Repository variable `WAF_DOMAIN_EXEMPT=true` | يصير فحص النطاق **مُسقِطاً** للبناء، لا متسامحاً |

الدرجة الرابعة هي التي تُغلق الوعد المكتوب في تقرير PR-003: كان الفحص متسامحاً لأن العطل خارج
المستودع. بعد الاستثناء يصير أي `403` انحداراً حقيقياً، ويجب أن يُسقط البناء.

## ٥. ما لا يفعله هذا

- **لا يُصلح الـWorker.** `403` من الحافة لا يصل إلى الـWorker أصلاً؛ الاستثناء يجعل الطلب يصل، ثم
  يحكم الـWorker. إن أعاد الـWorker `500` فذلك عطل آخر، والشعار لا يزال أحمر.
- **لا يُغني عن إعادة بناء التطبيق** إن كان قد شُحن قبل توجيه النطاق. التطبيق الحالي يوجّه إلى النطاق
  الرسمي (`PRIMARY_GATEWAY_URL`) مع محاولة واحدة على `workers.dev` عند كشف التحدي. بعد الاستثناء
  تصبح المحاولة الاحتياطية غير مستخدمة — ويجب أن تبقى **معلَنة** إلى أن تُثبت الدرجة الثالثة، ثم تُحذف.
- **لا يُلغى بالصمت.** `--rollback --apply` يحذف القاعدة؛ والمتغير `WAF_DOMAIN_EXEMPT` يعيد الفحص إلى
  وضع التسامح. لا يوجد إجراء في هذا المستودع يفتح النطاق بلا أثر مرئي.
