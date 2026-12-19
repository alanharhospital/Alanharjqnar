# تقرير PR-014 — تنفيذ توصيات التشخيص: ميزانيات الطبقات · إزالة `workers.dev` · توحيد معالجة الأخطاء

**الفرع:** `arena/133d409d-alanharjqnar` · **السند:** `docs/AUDIT_AI_PIPELINE.md`
**Room:** `version = 3` (بلا تغيير) · **اعتماديات جديدة:** صفر · **APK:** 35.8 MB من 38.00

---

## ٠. الخلاصة

1. **السقوف صارت لكل طبقة**: الأول **20,000 ms** والاحتياطي **15,000 ms**، مجموعهما 35 ث داخل وعد
   الشاشة (40 ث) وتحت مهلة الـWorker (38 ث)، وفوق زمن البوابة المرصود (11.4–12.9 ث).
2. **`workers.dev` أُزيل من الشيفرة والتطبيق**: لا مضيف ثانٍ، ولا ثابت قديم، ولا مسار شبكة.
3. **`4006` و`5016` يوقفان الشلال**: لا يُجرَّب مزوّد بعد حقيقة حسابية، والجملة العربية تبقى في القسم 2.
4. **القسم 2 يعرض سلسلة الأسباب كاملة** لا آخر رابط فيها.
5. **عطل ثانٍ اكتُشف أثناء التنفيذ ولم يكن في التشخيص**: الشلال لم يكن يقرأ `Result.failure` إطلاقاً.

---

## ١. الميزانيات — لماذا 20 و15، لا «رقم واحد»

| الطبقة | السقف | الأساس |
|---|---|---|
| Cloudflare (رسمي) | **20,000 ms** | أبطأ إجابة **ناجحة** مرصودة: `200 in 12911 ms` (تشغيل `50507559098`). 20 ث = هامش ≈1.55× |
| Groq (احتياطي) | **15,000 ms** | نقله 7 ث اتصال + 12 ث قراءة؛ سقف أدنى منه يقطع المكالمة قبل مقبسها |
| المجموع | **35,000 ms** | ≤ 40 ث (وعد التبويب) و≤ 38 ث (مهلة العامل) |
| الطابور المحلي | فوري | لا شبكة، لا يفشل |

**الثوابت** (`AiRoutingGateway.kt`):

```kotlin
const val PRIMARY_TIER_CEILING_MS: Long = 20_000L
const val FALLBACK_TIER_CEILING_MS: Long = 15_000L
const val TIER_CEILING_MS: Long = PRIMARY_TIER_CEILING_MS   // الاسم التاريخي = الطبقة الأولى
```

والاختيار في مكان واحد:

```kotlin
fun ceilingFor(provider: AiCallableProvider): Long = perTierCeilingMs
    ?: if (provider.providerType == AiProviderType.CLOUDFLARE) PRIMARY_TIER_CEILING_MS
    else fallbackCeilingMs
```

`perTierCeilingMs` صار `Long?` بقيمة `null`: التمرير الصريح يتجاوز **كل** الطبقات (لأنه مِقبض اختبار —
`DualCascadeCheck` يطلب «اترك مزوّداً معلّقاً بعد 150 ms»، ويجب أن يعني ذلك أي طبقة يختبرها).

---

## ٢. العطل الذي لم يكن في التشخيص: `Result.failure` كان يُقرأ كـ«مهلة»

هذه أهم نتيجة في هذا الـPR، وقد ظهرت لأن `TIER-BUDGET` ينفّذ سلوكاً حقيقياً بدل مقارنة أرقام:

```kotlin
// قبل PR-014
val attempt = withTimeoutOrNull(ceiling) {
    runCatching { provider.generate(prompt, systemPrompt) }   // Result<Result<String>>
        .onFailure { tierError = it }                        // ← يعمل فقط إن *رمى* المزوّد
        .getOrNull()
}
```

عقد المزوّد يعيد `Result`، والمزوّد الفاشل يعيد `Result.failure` **ولا يرمي**. لذا:

* `tierError` يبقى `null` عند كل فشل عادي (401، 429، 502، حصة، ترخيص)؛
* و`shortFailure(type, null, ceiling)` تُنتج `"GROQ: no response within 8000ms"` — **وصف خاطئ لسبب
  فراغ الشاشة**؛
* ولهذا لم يكن `GatewayFailureText` (جملة الحصة العربية التي أُضيفت في PR-013) يظهر أبداً في القسم 2،
  رغم أن البوابة كانت تقوله بوضوح.

**الإصلاح:** `attempt?.exceptionOrNull()?.let { tierError = it }` — فيُحفظ كلام المزوّد كما قاله.

**الأثر المرئي:** قسم 2 لم يعد يقول «انتهت المهلة» عن 401، بل `CLOUDFLARE: IllegalStateException: حصة
الاستدلال اليومية…`.

---

## ٣. الحصة والترخيص يوقفان الشلال

```kotlin
if (isDefinitive(tierError)) { logger(...); break }
```

`isDefinitive` يقرأ الرسالة (بكل سلاسل أسبابها) ويطابق `GatewayFailureText.isQuota` / `isLicence`.
ولأن الجملة العربية تعود عبر الشلال **مترجمة**، أُضيفت علامات عربية إلى الكاشف (`حصة الاستدلال`)،
وإلا لما عرف الكاشف نصّه الخاص.

**و`GatewayFailureText.isQuota` صار يطابق** `4006` · `daily free allocation` · `neurons` · `quota` ·
`حصة الاستدلال`. و`isLicence` يطابق `5016` · `prompt 'agree'` · `Community License` · `موافقة ترخيص` ·
`licence`.

---

## ٤. سلسلة الأسباب في القسم 2

`lastFailure` (متغيّر واحد يُكتب فوقه) صار `CascadeOutcome.failures: List<String>`:

```kotlin
val failureDetail: String? get() = failures.takeIf { it.isNotEmpty() }?.joinToString(" → ")
```

النتيجة على الشاشة عند فشلين: `CLOUDFLARE: … → GROQ: …` — قصة كاملة بدل آخر رابط.

---

## ٥. إزالة `workers.dev` — قرار لا تنظيف فقط

| قبل | بعد |
|---|---|
| `AiProviderModels.kt:38` `baseUrl = "…workers.dev/"` | `baseUrl = "https://ai.alanharhospital.com"` |
| `CloudflareWorkersAiProvider.LEGACY_WORKERS_DEV_HOST` | **حُذف** |
| `ORIGIN_SAFE_ENDPOINT = "…workers.dev/v1/chat/completions"` | `val ORIGIN_SAFE_ENDPOINT: String? = null` |
| إعادة محاولة تلقائية على المضيف القديم عند التحدي | **لا إعادة محاولة**: الخطأ يسمّي قاعدة WAF التي تُصلحه |

**لماذا لم يعد التحدي مبرّراً للاحتياطي:** السند الأصلي (PR-003) كان قياساً في تشغيل `49157974459`
حيث ردّ النطاق الرسمي بتحدٍّ. الحل الصحيح دائماً كان على الحافة — استثناء WAF لـ`/health` و`/v1` —
وهو ما يطبّقه `.github/workflows/waf-exception.yml`. والقياسات الحالية (تشغيلات `50509118318`
و`50521651797`) تُظهر النطاق الرسمي يرد **200** بلا تحدٍّ. فبقي الاحتياطي مخاطرة بلا سبب: مضيف في
التطبيق، وسطر يُطبع في الإعدادات، ومسار في `GeminiScientificAssistant`.

**ما لم يُفقد:** آلية كشف التحدي باقية (`isEdgeChallenge`)، ومعامل `originSafeEndpoint` باقٍ ليُمرَّر
صراحةً من اختبار أو قرار مالك لاحق — قرار على السجل، لا افتراضي مدفون في ثابت.

**والفحص الذي يحرس ذلك:** `cf.no.legacy.workers.dev.host` و`cf.challenge.never.retries.another.host`.

---

## ٦. حزم التحقق — ترقية لا إسقاط

| الملف | التغيير |
|---|---|
| `verification/AssistantScreenContractCheck.kt` | `screen.ceiling.is.8000ms` ⇒ أربعة فحوص: 20,000 / 15,000 / الاسم التاريخي / ≥ المرصود 13,000 / مجموع ≤ 40,000 |
| `verification/CloudflareGatewayCheck.kt` | `cf.ceiling.is.8s` ⇒ `cf.ceiling.primary.is.20s` + `cf.ceiling.fallback.is.15s` + `cf.budget.coherent` + حذف فحوص المضيف القديم واستبدالها بفحصَي «مضيف واحد» |
| `verification/TierBudgetCheck.kt` | **جديد** — 34 فحصاً **منفَّذاً** بزمن حقيقي (~26 ث) |
| `verification/run_all_checks.sh` | حزمة `TIER-BUDGET` |

### ما يفعله `TIER-BUDGET` فعلاً (لا يكتفي بالثوابت)

| الحالة | المتوقع | النتيجة |
|---|---|---|
| مزوّد أول يجيب بعد **12,500 ms** | `NETWORK_AI` من `CLOUDFLARE`، والاحتياطي لا يُستدعى | ✅ |
| مزوّد احتياطي يجيب بعد **13,500 ms** | `NETWORK_AI` من `GROQ` بعد فشل فوري للأول | ✅ |
| الأول يعيد جملة الحصة | الاحتياطي **لا يُستدعى**، والجملة العربية في القسم 2 | ✅ |
| فشلان عاديّان | الطبقتان تُجرَّبان، والسلسلة تحتوي الاثنين وتُوصل بـ`→` | ✅ |
| رفض ترخيص | مثل الحصة تماماً | ✅ |
| تصنيف `isDefinitive` | 4006 ونصّه العربي ⇒ نعم؛ 429 و`null` ⇒ لا | ✅ |

> هذا الفحص هو الذي كشف عطل `Result.failure` في §٢: الحالة الثالثة فشلت أول مرة لأن الاحتياطي
> استُدعي فعلاً — أي أن الاختبار أثبت العطل قبل أن يُصلَح.

---

## ٧. الأرقام

```
./verification/run_all_checks.sh
  TIER-BUDGET    TIER BUDGET CHECKS PASSED
  DUAL-CASCADE   DUAL CASCADE CHECKS PASSED
  VISION         VISION CLIENT CHECKS PASSED
  GATE-HASHES    14/14 OK
ALL VERIFICATION SUITES PASSED

cd cloudflare-worker && node verify-gateway.mjs
GATEWAY VERIFY PASSED (95 passed, 0 failed)
```

| البند | القيمة |
|---|---|
| APK — تشغيل **50528009777** | ✅ **35,770,531 B** = 34.13 MiB من 38,000,000 (الهامش 2,229,469 B) · كان 35,768,615 B قبل هذا الـPR (+1,916 B للشيفرة وحدها) |
| Room | `version = 3` — `JournalDatabase.kt` بلا تغيير، وهاشه ضمن 14/14 |
| اعتماديات | صفر (Coroutines و`HttpURLConnection` و`org.json` موجودة) |
| `workers.dev` في شيفرة التطبيق | **صفر** (تعليقات توضيحية فقط) |

---

## ٨. ما لم يُحلّ في هذا الـPR (بصراحة)

1. **المزوّدون ما زالوا في العميل.** Groq يُستدعى من الهاتف بمفتاح على الجهاز. نقلهم إلى البوابة
   (المقترح المعماري §٤.١ في تقرير التشخيص) يحتاج تغيير Worker وأسراراً وربما خطة مدفوعة — قرارك.
2. **الحصة المجانية.** `4006` حقيقة حسابية؛ 10,000 neurons/يوم لا تكفي بوابة سريرية. الإصلاح خطة، لا كود.
3. **`10,000` ليست قياساً على شبكة يمنية.** الأرقام المستشهد بها من مشغّل GitHub، أي أنها **أفضل** من
   الواقع على 4G؛ لذلك اختير هامش 1.55×.
4. **`AIProviderSettingsSection` يعرض baseUrl** — الآن يعرض النطاق الرسمي، لكن عرض أي عنوان في واجهة
   سريرية يبقى تفصيلاً يستحق المراجعة.
