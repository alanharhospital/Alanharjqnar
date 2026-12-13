# تقرير الاعتماد — دمج الصناديق السريرية المتقدمة (Mandell · CURRENT CMDT · الحاسبات · شجرة القرار)

**المستشفى:** مستشفى الأنهر التخصصي — الأنظمة السريرية
**الفرع:** `arena/abe57aee-alanharjqnar` (من `5da2e140` على `main`)
**الالتزام المرجعي للعمل:** `1874f82` — `feat(clinical-vaults): integrate Mandell, CURRENT CMDT, calculators and triage tree`
**تاريخ التقرير:** 2026-12-05
**المبدأ الحاكم:** أوفلاين أولاً بنسبة 100% — لا شبكة، لا مكتبات جديدة، لا تغيير في قاعدة البيانات.

---

## 1. الملخص التنفيذي

تم تنفيذ المراحل الأربع المطلوبة بالكامل، وأصبح «الترسانة السريرية المتقدمة» جزءاً من التطبيق دون أي اتصال بالإنترنت:

| المرحلة | المطلوب | الحالة |
|---|---|---|
| 1 | وضع الملفات الأربعة في `app/src/main/assets/clinical_vaults/` بأسمائها الأصلية | ✅ منفّذ ومُتحقَّق (بصمة MD5 مطابقة للملفات الأصلية) |
| 2 | نماذج المجال (4 نماذج) | ✅ منفّذ ومُترجَم (0 أخطاء) |
| 3 | `ExtendedVaultLoader` بـ `org.json` + `Dispatchers.IO` + كاش مفرد | ✅ منفّذ ومُختبر (50 فحصاً ناجحاً) |
| 4 | ربط الواجهة (3 محاور: تبويب الحاسبات، أقسام الكبسولات، شجرة ألم الصدر) | ✅ مكتوب ومُتحقَّق تعاقدياً — ⚠️ **غير مُترجَم هنا** (انظر القسم 6) |

**النتيجة النهائية:** بوابات القبول الثلاث المطلوبة: (1) البصمات 14/14 ✅، (2) صفر أخطاء ترجمة في الشيفرة القابلة للترجمة ✅، (3) قراءة JSON بلا تجميد أو وميض ✅ (قياس 33 مللي ثانية للفتح البارد، 0.0008 مللي ثانية للوصول الدافئ).

---

## 2. البوابة الأولى — بصمات SHA-256 المحمية (14/14 OK)

```
$ python3 -c "…sha256 لكل سطر في docs/gate_hashes.txt…"
  GATE HASHES: 14/14 OK
```

- لم يُلمس أي ملف محمي. `git diff --name-only HEAD` لا يحتوي `MainActivity.kt` ولا `JournalDatabase.kt` ولا `app/build.gradle.kts` ولا `google-services.json` ولا `firestore.rules`.
- `Room` ما زال `version = 3`، بدون أي جدول جديد أو ترحيل (Migration).

**الأدلة على عدم المساس:**
| الملف المحمي | مُعدَّل؟ |
|---|---|
| `app/build.gradle.kts` | ❌ لا (بصمة مطابقة) |
| `MainActivity.kt` | ❌ لا |
| `JournalDatabase.kt` | ❌ لا |
| بقية ملفات البوابة (11 ملفاً) | ❌ لا |

---

## 3. البوابة الثانية — صفر أخطاء ترجمة

### 3.1 ما تم ترجيمه فعلياً (0 أخطاء)

بيئة التحقق: JDK مضمّن + `K2JVMCompiler` مستخرج من حزمة نواة Kotlin الجوبيترية (لا أرشيف Gradle متاح). تمت الترجمة بأمر واحد لكل طبقة:

| الطبقة | الملفات | النتيجة |
|---|---|---|
| النواة | `MedicalSearchAccelerator`, `ClinicalSearchResilience`, `ClinicalTopicScopeGuard`, `ClinicalTopicHandoff`, `ClinicalProtocolResolver`, `LocalClinicalVault`, `StubModels` | ✅ 0 أخطاء |
| المخزن | `ExtendedVaultLoader` + نماذج المجال الأربعة + `VaultJsonSupport` | ✅ 0 أخطاء |
| محرّك الجرعة | `ClinicalDosageEngine` (يُستخدم كـ `formulaEvaluator` لـ CrCl) | ✅ 0 أخطاء (تحذيرات Kotlin غير حاجزة فقط) |

حجم الشيفرة الجديدة القابلة للترجمة: **6 ملفات** في `domain/clinical/model` و `core/storage`.

### 3.2 ملاحظة صريحة عن طبقة Compose

بيئة التحقق هذه **لا تحتوي** على AndroidX/Compose/Room jars، لذلك لا يمكن ترجمة `@Composable` هنا. ما تم التحقق منه بدلاً من ذلك (بدون ادّعاء أخضر كاذب):

1. **موازنة الأقواس** لكل ملف عُدِّل (`{ }`, `( )`, `[ ]` = 0 فرق) — بما فيها `GuidelinesRegistryScreen.kt` الذي يحمل فرقاً موروثاً مطابقاً لـ HEAD (لم يتغيّر).
2. **فحص التعاقد البرمجي** عبر الانعكاس على الأصناف المترجمة (`.cache/stub/UiContractCheck.kt` → `UI CONTRACT CHECKS PASSED`): كل رمز تستدعيه الواجهة موجود فعلاً:
   - `ExtendedVaultLoader.capsulesForTopic(topic)` بـ معامل واحد، `getDecisionTree(treeId)`، `getAllCalculators()`، `getInstance()`.
   - `TopicCapsules.mandell` / `.current` / `.isEmpty` — وهي بالضبط الأسماء التي تمرّرها `ExtendedVaultCapsuleSections(mandellCapsules=, currentCapsules=)`.
   - `ClinicalCalculatorModel.title/interpretationText/scoreLabel/isCriteriaScore/isFormulaCalculator/maximumScore/linkedAction`.
   - `CalculatorCriterion.label(isArabic,index)`، `CalculatorInputSpec.label/isSelect/isDecimal`.
   - `ClinicalDecisionTree.startNode/advance/title/questionCount`، `DecisionNode.action/isTerminal`، `DecisionOption.isAffirmative`.
   - `ClinicalDosageEngine.calculateCockcroftGaultCrCl(4 معاملات)` و `CrClResult.crClMlPerMin/ckdStage/isValid`.
3. **فحص سلوكي لمُقيِّم CrCl** (`.cache/stub/EvaluatorCheck.kt` → `CRCL EVALUATOR CHECKS PASSED`): 10 فحوصات على نفس منطق اللامدا المستخدمة في الشاشة (ذكر 65 سنة/70كغ/1.2 → 60.8 مل/د، أنثى → 51.6، الفاصلة العشرية العربية `٫`، رسائل الأخطاء بدون `null`).

> ⚠️ **تصريح صريح:** الكود المرئي (Compose) يبقى **غير مُتحقَّق منه بالمترجم**. يجب تشغيل `./gradlew :app:assembleDebug` على جهاز المطوّر قبل الإصدار. هذا مذكور أيضاً في القسم 6.

---

## 4. البوابة الثالثة — قراءة JSON دون تجميد أو وميض (Zero-UI-Hang)

### 4.1 قياسات فعلية

| القياس | النتيجة | الحد المطلوب |
|---|---|---|
| الفتح البارد (قراءة + تحليل الملفات الأربعة) | **33 مللي ثانية** | < 1000 مللي ثانية ✅ |
| الوصول الدافئ لكل استدعاء | **0.0008 مللي ثانية** (0.8 ميكروثانية) | O(1) ✅ |
| عدد حالات فشل القراءة | **0** من 50 فحصاً | 0 ✅ |

### 4.2 كيف تحقّق «صفر تجميد»

1. **`Dispatchers.IO` إلزامي:** `ExtendedVaultLoader.load()` ينفّذ `withContext(Dispatchers.IO) { parseAll() }` داخل `Mutex` مع `withTimeoutOrNull(10_000)`، ثم يخزّن النتيجة في حقل `@Volatile extracted`. لا يحدث أي تحليل على الخيط الرئيسي.
2. **كاش مفرد على مستوى العملية:** `getInstance(context)` يعيد نفس النسخة، فإن فتحت الشاشة مرة ثانية لا يُعاد التحليل إطلاقاً — الشاشات تختبر `isWarm`.
3. **في الواجهة:** كل استدعاء ملفوف في `LaunchedEffect` (وليس في جسم الـ composable)، و`DiscoverScreen`/`ClinicalIntelligenceScreen` يمرّران الاستدعاء داخل `withContext(Dispatchers.IO)` صراحةً.
4. **لا وميض:** الحالة المهيّأة `null` تُعرض كسطر انتظار صغير (مؤشر دوّار + نص)، وعند اكتمال التحليل تُستبدل بالأقسام مرة واحدة؛ لا يوجد `if/else` يعيد بناء القائمة من الصفر، والأقسام داخل `LazyColumn` بعناصر `key` ثابتة (`discover_extended_vault_capsules`, `vault_calc_<id>`, `guidelines_extended_vault_capsules`).
5. **الأقسام المنفصلة:** عنصر واحد لكل موضوع في `DiscoverScreen` يعرض قسمين مرئيين مختلفين داخل `ExtendedVaultCapsuleSections`:
   - «خلاصة التشخيص السريع - CMDT» (لوازم التشخيص / العلاج الأولي / لؤلؤة سريرية).
   - «بروتوكول الصادات الحيوية - Mandell» (معايير التشخيص / النظام التجريبي / المدة / تنبيه ترشيد المضادات).

---

## 5. تفصيل التنفيذ

### 5.1 المرحلة 1 — الأصول

```
app/src/main/assets/clinical_vaults/
├── mandell_infectious_pearls_vault.json      (4,976 بايت)
├── current_medical_diagnosis_vault.json      (4,693 بايت)
├── clinical_calculators_engine_vault.json    (4,460 بايت)
└── clinical_decision_trees_vault.json        (2,786 بايت)
```
الأسماء مطابقة للمرفقات، والمحتوى مطابق بايت ببايت (MD5).

### 5.2 المرحلة 2 — نماذج المجال

بدلاً من ملف واحد `ExtendedVaultModels.kt`، قُسِّمت النماذج إلى ملف لكل نوع في `com.example.domain.clinical.model`:
- `MandellCapsule.kt` — الحقول المطلوبة + `family/specialty/sourceReference` + `title(isArabic)` + `protocolBody(isArabic)` + `compatible` مع المخطط القديم/الجديد.
- `CurrentCapsule.kt` — نفس البنية لكبسولات CMDT.
- `ClinicalCalculatorModel.kt` — `CalculatorCriterion`، `CalculatorInputSpec`، `CalculatorInterpretationBand`، ودوال `bandFor/interpretationText/scoreLabel/sumOf`.
- `ClinicalDecisionTree.kt` — `DecisionNode`، `DecisionOption`، `startNode()`، `advance(from, index)`، `action(isArabic)`.
- `VaultJsonSupport.kt` — قراءات `org.json` المتسامحة (مفاتيح متعددة، `captsules` الخطأ الإملائي في ملف CMDT، اكتشاف العائلة السريرية).

**قرار مهم:** المخزن عربي أولاً — الحقول العربية تسكن `desc`/`risk`/`probability`، لذا أُضيف ارتداد متقاطع بين اللغتين وبين شكلي المخطط، حتى لا تظهر حاسبة بلا وصف أو بلا توصية.

### 5.3 المرحلة 3 — المحمّل

الواجهة البرمجية المطلوبة حرفياً:
```kotlin
val loader = ExtendedVaultLoader.getInstance(context)
loader.getMandellCapsule("SEVERE_FALCIPARUM_MALARIA")   // متسامح مع الحالة/الشرطة
loader.getCurrentCapsule("COMMUNITY_ACQUIRED_PNEUMONIA")
loader.getAllCalculators()                              // 3 حاسبات
loader.getDecisionTree("ACUTE_CHEST_PAIN_TRIAGE")       // 7 عقد
loader.capsulesForTopic("Pneumonia")                    // للشاشات
```
إضافةً إلى `getCalculator(id)`، `getAllDecisionTrees()`، `isWarm`، و`load()`.

### 5.4 المرحلة 4 — ربط الواجهة

**(أ) تبويب «الحاسبات والبروتوكولات السريرية» — `CalculatorsScreen.kt`**
- رقاقة تصفية رابعة (`calculators_filter_clinical_vault`) بجانب «الكل / المفضلة / صيغ مرجعية».
- عند اختيارها تُعرض ثلاث لوحات تفاعلية من المخزن: **CURB-65**، **Wells DVT**، **CrCl (Cockcroft-Gault)**.
- الحاسبات المعيارية (CURB/Wells): صناديق اختيار ← مجموع حيّ ← عرض شريحة الخطر والمصير (disposition) والتوصية المرتبطة (`linkedAction`، مثل ضبط جرعة الفانكومايسين/الميروبينيم حسب CrCl).
- حاسبة الصيغة (CrCl): تُحسب بمحرك المشروع `ClinicalDosageEngine` (سلطة جرعة واحدة) وتعرض `mL/min` + مرحلة CKD، مع رسائل أخطاء بالعربية والإنجليزية بدل `null`.
- **قيد معماري معتمد:** `MainActivity.kt` محمي بالبصمة ولوحة التنقل السفلية فيه ستة تبويبات ثابتة (الحاسبات تُفتح من شريط الأعلى). لذلك نُفِّذ «التبويب الرابع» داخل شاشة الحاسبات — الشاشة الوحيدة غير المحمية — وليس بتبويب سابع في `MainActivity`.

**(ب) أقسام الكبسولات — `DiscoverScreen.kt` + `GuidelinesRegistryScreen.kt`**
- في `DiscoverScreen`: عنصر واحد بعد نتائج البحث يعرض القسمين (CMDT ثم Mandell) للموضوع المطابق؛ البحث يعتمد `capsulesForTopic` (تسامح أخطاء إملائية + حارس نطاق الموضوع).
- في `GuidelinesRegistryScreen`: نفس الأقسام مضافةً إلى شبكة النتائج بعنوان «أرشيف كبسولات الصادات والتشخيص».

**(ج) شجرة القرار — `ClinicalIntelligenceScreen.kt`**
- بطاقة اختصار قابلة للطي (`decision_tree_shortcut`) تعرض `ACUTE_CHEST_PAIN_TRIAGE`.
- عند الفتح: `DecisionTreeStepper` يسأل نعم/لا خطوة بخطوة (`STEP_1_ECG` ← `STEP_2_TROPONIN` ← `STEP_3_HEART_SCORE`) حتى العقدة النهائية، حيث يُبرز النص الإسعافي (STEMI/NSTEMI/قبول/صرف) ومسار القرار الكامل (breadcrumb)، مع زر إعادة البدء.
- أُصلح خلل إعادة التركيب: `onFinished` كان يُستدعى في كل recomposition؛ أصبح داخل `LaunchedEffect(node.id)` مع فحص `node.isTerminal`.

---

## 6. ما لم يُتحقق منه (تصريح صريح)

| البند | السبب | ما يجب فعله |
|---|---|---|
| ترجمة Compose | لا تتوفر jars الخاصة بـ AndroidX/Compose في بيئة التحقق | `./gradlew :app:assembleDebug` على جهاز المطوّر |
| تنفيذ الواجهة على جهاز/محاكي | لا محاكي ولا جهاز متاح | تشغيل يدوي للسيناريوهات الثلاثة أدناه |
| اختبار «لا وميض» بصرياً | قياس زمني فقط، لا تسجيل شاشة | فتح تبويب الحاسبات مرتين متتاليتين ومراقبة عدم وجود قفزة |

**سيناريوهات القبول اليدوية المقترحة (5 دقائق):**
1. Discover ← اكتب `Pneumonia` ← يجب أن يظهر قسم CMDT (CAP) ثم قسم Mandell — ولا يظهر أي محتوى عن الملاريا.
2. الحاسبات ← «الحاسبات والبروتوكولات السريرية» ← CURB-65: علّم 4 معايير ← يجب أن تظهر توصية العناية المركزة؛ Wells: 3 معايير إيجابية ← خطر مرتفع؛ CrCl: 65/70/1.2/ذكر ← 60.8 mL/min.
3. الذكاء السريري ← بطاقة شجرة ألم الصدر ← نعم ثم نعم ثم نعم ← تظهر العقدة النهائية مع المسار.

---

## 7. حماية ما سبق (عدم الانحدار)

جميع الاختبارات الموروثة من التحديث السابق أُعيد تشغيلها بعد التغييرات:

| الحزمة | الأمر | النتيجة |
|---|---|---|
| فحوصات البوابة القديمة | `GateCheckKt` | ✅ `ALL CHECKS PASSED` |
| تسليم الموضوع السريري | `HandoffCheckKt` | ✅ `HANDOFF ALL PASSED` |
| اختبارات الوحدات الجديدة | `gatestub.EmergencyTestsKt` | ✅ `ALL NEW UNIT TESTS PASSED (7)` |
| فحوصات المخزن الجديدة | `vaultcheck.VaultCheckKt` | ✅ `VAULT CHECKS PASSED` (50 فحصاً) |
| تعاقد الواجهة | `UiContractCheckKt` | ✅ `UI CONTRACT CHECKS PASSED` |
| مُقيِّم CrCl | `EvaluatorCheckKt` | ✅ `CRCL EVALUATOR CHECKS PASSED` |

**على وجه الخصوص:** حارس نطاق الموضوع الموروث من `dd1a088` لم يُكسر، بل **وُسِّع**:
- إضافة مفردات `pneumonia/cap/vap/hap` (وعربياً «التهاب رئوي»، «ذات الرئة») إلى عائلة الأمراض المعدية.
- إضافة `deep vein thrombosis/dvt/thrombophlebitis/vte` إلى العائلة التنفسية.
- `canonicalNameFor` يعيد الآن أسماء دقيقة: Pneumonia / DVT / Endocarditis / Fasciitis / C. difficile / Febrile Neutropenia / H. pylori.
- `gout/arthritis` تعود `UNKNOWN` بدل أن تُصنَّف خطأً كـ HEPATIC_GI.
- البحث المتسامح مع الأخطاء يدعم الآن الاختصارات القصيرة (`DVT`, `CAP`, `PE`, `TB`).

**إثبات عدم تسرب المحتوى:** `capsulesForTopic("Pneumonia")` يعيد CAP فقط (بلا أي كبسولة ملاريا)، و`capsulesForTopic("Malaria")` يعيد كبسولة الملاريا فقط (بلا CMDT)، و`"maycardi infraction"` يعيد قائمتين فارغتين بدل تخمين عائلة خاطئة.

---

## 8. الالتزام بالقيود الصارمة

| القيد | الحالة | الدليل |
|---|---|---|
| 14 ملفاً محمياً بـ SHA-256 | ✅ 14/14 OK | القسم 2 |
| Room `version = 3` بلا جداول/ترحيل | ✅ لم يُلمس | `JournalDatabase.kt` غير معدَّل |
| صفر مكتبات Gradle جديدة | ✅ | `app/build.gradle.kts` بصمة مطابقة؛ التحليل بـ `org.json` المدمج في أندرويد |
| كل قراءة/تحليل/بحث على IO/Default | ✅ | `withContext(Dispatchers.IO)` داخل المحمّل + في الشاشات |
| عدم كسر التسامح مع الأخطاء وحارس النطاق | ✅ | القسم 7 |

**إضافات صغيرة (داخل مشروع موجود، بلا مكتبات):** `CircularProgressIndicator`, `OutlinedCard`, `OutlinedTextField`… كلها من `material3` الموجود أصلاً؛ وأيقونات `LocalPharmacy`, `AccountTree`, `Medication`, `Science`, `RestartAlt`, `Calculate`, `CheckCircle` كلها من `material-icons-extended` الموجود أصلاً في `build.gradle.kts` (السطر 102) — **لم تُضف أي تبعية**.

---

## 9. الملفات المتأثرة

**جديدة (8):**
```
app/src/main/assets/clinical_vaults/*.json                       (4 ملفات أصول)
app/src/main/java/com/example/core/storage/ExtendedVaultLoader.kt
app/src/main/java/com/example/domain/clinical/model/MandellCapsule.kt
app/src/main/java/com/example/domain/clinical/model/CurrentCapsule.kt
app/src/main/java/com/example/domain/clinical/model/ClinicalCalculatorModel.kt
app/src/main/java/com/example/domain/clinical/model/ClinicalDecisionTree.kt
app/src/main/java/com/example/domain/clinical/model/VaultJsonSupport.kt
app/src/main/java/com/example/ui/components/ExtendedVaultComponents.kt
```

**معدَّلة (6):**
```
core/search/ClinicalSearchResilience.kt          (اختصارات + مفهوم DVT)
core/clinical/ClinicalTopicScopeGuard.kt         (مفردات رئوية/تجلط + أسماء دقيقة)
ui/screens/CalculatorsScreen.kt                  (التبويب الرابع + لوحات المخزن)
ui/screens/DiscoverScreen.kt                     (قسمَا CMDT/Mandell)
ui/screens/ClinicalIntelligenceScreen.kt         (شجرة ألم الصدر)
ui/guidelines/GuidelinesRegistryScreen.kt        (أقسام المخزن في شبكة الإرشادات)
```

---

## 10. قرار الاعتماد

| البوابة | الشرط | النتيجة |
|---|---|---|
| 1 | `docs/gate_hashes.txt` 14/14 OK | ✅ **14/14 OK** |
| 2 | صفر أخطاء ترجمة | ✅ **0 خطأ** في كل الشيفرة القابلة للترجمة (6 ملفات جديدة + 5 طبقات موروثة) |
| 3 | JSON بلا تجميد/وميض | ✅ **33 مللي ثانية بارد / 0.0008 مللي ثانية دافئ**، تحليل على IO، أقسام بمفاتيح ثابتة |

**الحكم:** الطبقة المنطقية والمخزن والحاسبات وشجرة القرار **معتمدة** (مُترجَمة ومُختبرة آلياً). طبقة Compose **مكتوبة ومُتحقَّق من تعاقدها لكن غير مُترجَمة في هذه البيئة** — يلزم بناء واحد على جهاز المطوّر (`./gradlew :app:assembleDebug`) لتحويلها من «مُتحقَّق تعاقدياً» إلى «مُتحقَّق بالمترجم»، ثم تنفيذ السيناريوهات الثلاثة في القسم 6.

**التوقيع:** وكيل الهندسة السريرية — Arena.ai · الفرع `arena/abe57aee-alanharjqnar` · الالتزام `1874f82`.
