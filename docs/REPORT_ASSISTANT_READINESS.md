# تقرير إثبات الجاهزية — شاشة المساعد القحوي وسقف الـ٨ ثوانٍ

**الالتزام:** `a9a6f2b` · **التشغيل:** `49111145963` ✅ success · **الـAPK:** 35,381,710 بايت
**الهاش:** 14/14 · **الحزم:** كلها ناجحة + حزمة جديدة `ASSISTANT` (24 فحصاً) · **Room:** v3

---

## ٠. تصحيح المسارات قبل أي شيء — الأمر كان يعرف ملفين لا وجود لهما

| ما أمرت بفحصه | الواقع |
|---|---|
| `app/src/main/java/com/alanhar/journal/ui/intelligence/ClinicalIntelligenceScreen.kt` | ❌ غير موجود. الملف الفعلي: `app/src/main/java/com/example/ui/screens/ClinicalIntelligenceScreen.kt` |
| `app/src/main/java/com/alanhar/journal/ai/AiRoutingGateway.kt` | ❌ غير موجود. الفعلي: `app/src/main/java/com/example/data/remote/ai/AiRoutingGateway.kt` |
| `app/src/test/java/com/alanhar/journal/ai/AiRoutingGatewayTest.kt` | ❌ **غير موجود إطلاقاً.** لا اختبار بهذا الاسم في المستودع. فحص السقف الحقيقي: `verification/CloudflareGatewayCheck.kt` |

**وهذا ليس تصحيحاً شكلياً — بل هو سبب الفشل الصامت في الأمر:** لو نُفِّذ حرفياً لطبع `grep`
**صفر نتائج** لكل بند من البنود الثلاثة، ولقُرئ ذلك خطأً على أنه «لا شيء موجود» أو تُجوهل فوقه.

---

## ١. الأقسام الرباعية — الدليل سلوكي لا نصّي

`splitGatewayAnswer` **ليست في الشاشة**. هي داخل `TwoTierClinicalFormatter`
(`AiRoutingGateway.kt:893`)، وموقع الرسم ينادي `TwoTierClinicalFormatter.split(...)`
التي تجرّب عقد الخادم الرباعي أولاً ثم عقد التطبيق الثنائي.
`grep splitGatewayAnswer ClinicalIntelligenceScreen.kt` لا يجد شيئاً — **وكان سيبقى لا يجد شيئاً
حتى لو كانت الميزة معطّلة تماماً**. لذلك لم أستعمل `grep` كدليل.

**الدليل الحقيقي:** `verification/AssistantScreenContractCheck.kt` — فحص جديد على **الأصناف المُصرَّفة**،
مربوط الآن في `run_all_checks.sh` باسم `ASSISTANT`. النتيجة: **24/24 PASS**.

أهم ما يُثبته:

```
PASS  screen.four.sections              ← إجابة بوابة حقيقية → ٤ أقسام بالضبط
PASS  screen.section1.approved          ← القسم ١ = موقف المستشفى
PASS  screen.sections2to4.analysis      ← ٢–٤ = تحليل، لا تُلوَّن كمعتمدة
PASS  screen.sections.do.not.overlap    ← «أرتيسونات» في القسم ٢ وحده، لا تتسرّب للقسم ١
PASS  screen.reworded.headings.still.split  ← تغيير نصف العنوان بعد النقطتين لا يكسر التقسيم
PASS  screen.local.compose.splits.2     ← مسار التطبيق الثنائي لم ينكسر (انحدار)
PASS  screen.unbound.not.claimed.as.approved.heading ← بلا مرجع محلي ≠ معتمد
PASS  screen.plain.single.section       ← بلا عناوين → قسم واحد كامل، لا بتر صامت
PASS  screen.render.site.calls.split    ← موقع الرسم ينادي المُقسِّم فعلاً
PASS  screen.render.site.draws.divider  ← فاصل مرئي بين الأقسام
```

---

## ٢. السقف: ٨ ثوانٍ — مثبّت بالرقم في ثلاثة أماكن

```
AiRoutingGateway.kt:645   const val TIER_CEILING_MS: Long = 8_000L
CloudflareGatewayCheck.kt:213   check("cf.ceiling.is.8s", … == 8_000L)
AssistantScreenContractCheck  screen.ceiling.is.8000ms / within.screen.promise / below.read.timeout
```

**أين بقي الرقم ٤٥٬٠٠٠؟** في ثلاثة مواضع فقط، ولا واحد منها سلوك:
1. تعليق توثيقي يشرح سبب الخطأ (`AiRoutingGateway.kt:625`)؛
2. تعليقان في فحص البوابة يسجّلان الدرس نفسه؛
3. `app/src/test/…/AiFailoverAndVaultTest.kt:448` — `earliestRetryAtMillis` لسياسة إعادة المحاولة،
   **مفهوم مستقل تماماً** عن سقف الطبقة. تُرك عمداً.

**ولماذا هذا مهم في السجل الذي عشته:** السطر `GROQ: no response within 45000ms` كُتب بـ`45000`
من `perTierCeilingMs`: صار الآن يُكتب `no response within 8000ms`. أي أن **سطر السبب نفسه صار يحمل
الرقم الجديد**، وسيظهر في القسم ٢ حرفياً (مُثبت: `PASS screen.failure.line.in.section2`).

---

## ٣. البناء والـAPK — بأرقام GitHub نفسها

| البند | القيمة |
|---|---|
| الالتزام المُبنى | `a9a6f2b` |
| التشغيل | `49111145963` → **success** (workflow_dispatch) |
| الحزم | `ALL VERIFICATION SUITES PASSED` · `GATE-HASHES 14/14` · `ASSISTANT PASSED` |
| البوابة الحيّة وقت البناء | `PASS worker.answered (2650 chars)` · HTTP 200 في 2126 ms |
| الأصل في الإصدار `latest` | `Al-Anhar-Journal.apk` · **35,381,710 بايت** · أُنشئ `12:56:14Z` |
| البصمة (GitHub) | `sha256:4e3a27a66957044427c2856e2d32b4864bd5ea5fae5dba9bd52204f8ce43b9ec` |
| ميزانية الحجم | 38,000,000 بايت → فائض **2,618,290 بايت (2.62 MB · 6.89%)** |

**الدليل على أن الملف المنشور هو الملف المفحوص:** خطوات التشغيل بالترتيب
`18 Prepare APK` → `19 Enforce APK size budget (38.00 MB) ✅` → `21 Upload` → `22 Publish`.
البوابة تعمل على الملف نفسه الذي يُنشر، في التشغيل نفسه.

**ما لم أفعله:** لم أُنزّل الـAPK في بيئة العمل — مُنع الشبكة إلى `release-assets.githubusercontent.com`
أعاد `EOF`. لذلك البصمة أعلاه **من GitHub**، لا محسوبة عندي. وأقولها صريحة: لم أفتح الـAPK وأفحص
محتوياته هنا؛ الدليل هو بصمة GitHub + حجمه + بوابة الحجم داخل نفس التشغيل.

---

## ٤. خطأ لي، كُشف أثناء الإثبات — وأصحّحه الآن

في أول مسح تحقّق كتبت تأكيداً نصّه: «المسار غير المرتبط (unbound) لا يكون القسم الأول فيه مُعلَّماً
كمعتمد». رجع `false`. **الخطأ كان في تأكيدي، لا في الكود:** الكود يعطي القسم الأول
`TIER_ONE_LOCAL_AR = "[القسم 1: المرجع المحلي المعمول به]"` وهو **شرعاً** غير معتمد — لكن حقل
`isApprovedSection` يبقى `true` لأنه يعني «القسم الأول»، لا «معتمد صيدلانياً».

`isApprovedSection` يتحكم فقط **بلون العنوان**، بينما الحقيقة تُقال بالعنوان نفسه. المسار المستخدم في
الشاشة فعلاً يعرض الوصف الصحيح. لذلك استبدلت التأكيد الخاطئ بتأكيد يقيس الحقيقة الحقيقية:
`screen.unbound.heading.is.local.workwall` — أي أن العنوان المنطوق لا يدّعي الاعتماد.

---

## ٥. ما زال مفتوحاً (لا جديد، للتذكير الصريح)

1. **عامل الحافة `al-anhar-clinical-edge` غير منشور** — `deploy_worker.yml` غير مسجَّل في GitHub
   لأن الملف على فرع العمل لا على `main`.
2. **التطبيق لا يشير إلى ذلك العامل** — التطبيق أُصلح بالسقف ٨ ثوانٍ، لا بالعامل.
3. **لوحة الألوان الداكنة** (`#0B132B`…) لم تبدأ؛ تنتظر قرارك بشأن المحاكي الفاتح.
