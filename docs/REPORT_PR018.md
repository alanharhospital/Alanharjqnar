# REPORT — PR-018: محرّك الرؤية الموحّد (المختبر + ECG + الأشعة + مساعد القهوي)

> الفرع: `arena/133d409d-alanharjqnar` · الإصدار: **1.6.0 (versionCode 4)** · Room: `version = 3` بلا تغيير.

---

## 1. ما طُلب، وما نُفِّذ

| الطلب | التنفيذ | الملف |
|---|---|---|
| إهمال الـregex الهشّ في قراءة تقارير المختبر | صار القارئ السحابي هو المسار الرئيسي؛ `LabReportReader` بقي **احتياطياً بلا إنترنت** وموسوماً `@Deprecated` | `ui/screens/CaseAnalyzerTab.kt`، `domain/labs/LabReportReader.kt` |
| تقارير متعددة الأعمدة ⇒ ضغط 1024×1024 (~150–250KB) ⇒ البوابة ⇒ JSON منظّم ⇒ تعبئة تلقائية | `ClinicalImageCompressor` + `VisionPrompts` + `VisionReadingParser` + `VisionLabBinder` | `data/remote/vision/`، `domain/vision/` |
| ربط المختصرات الكلاسيكية بالحديثة (S-GOT→AST، S-GPT→ALT) | في البرومبت **وفي** خريطة محلية (`ABBREVIATIONS`) — الخريطة المحلية هي المرجع | `domain/vision/VisionReading.kt` |
| قارئ الأشعة/السونار/ECG في «الصور والمعلومات الإضافية» بزرّين | `VisionImagingActions` بزرّ 📷 لكل نوع + معرض | `ui/vision/VisionCaptureButtons.kt` |
| إرفاق صورة في مساعد القهوي | زر 📷 بجانب حقل السؤال + شريحة مرفق + إرسال عبر مسار الرؤية وعرض الأقسام الأربعة | `ui/components/AlQahwiAssistantSection.kt` |

## 2. القرار المعماري: لا تعديل على الـWorker

الـWorker (`vision-clinical.js`) يغلّف **كل** ردّ بـ`dualEnvelope` بغضّ النظر عن مخرج النموذج، و`VISION_MODEL_ID` ثابت خادمياً. لذا فإضافة `response_format` إلى جسم الطلب لا تضمن JSON صافياً. القرار:

* البرومبت يطلب **JSON فقط** بصيغة محددة لكل نوع صورة.
* التطبيق يستخرج **أول كائن JSON متوازن** من داخل الظرف النصّي (`extractJsonObject` / `balancedObject`، يحترم السلاسل والهروب)، ثم يقع على مسح سطري احتياطي إن لم يوجد JSON.
* النتيجة: عقد الـWorker بلا تغيير، ولا اعتماد على سلوك حواف غير موثّق.

## 3. ثلاث قواعد للكتابة في ملف المريض

1. **أول قيمة تفوز.** حقل أدخله الطبيب بيده لا يُستبدل بصورة؛ تُعرض القراءة كـ«بقيت كما أدخلتها».
2. **الوحدة تُفحص لا تُفترض.** كرياتينين `88 µmol/L` **لا** يُكتب في حقل `mg/dL`؛ يُضاف إلى «فحوصات أخرى» بنصه. كتابته كما هي كانت ستظهر كقصور كلوي حاد أمام المحلّل التالي.
3. **لا شيء يُسقط.** كل ما لم يُكتب يظهر في نافذة النتيجة ويُلحق بملاحظة الحالة.

## 4. الملفات

**جديدة (8):**

| الملف | الدور |
|---|---|
| `domain/vision/VisionPrompts.kt` | نصوص البرومبت الأربعة + مخططات JSON + جدول المختصرات |
| `domain/vision/VisionReading.kt` | `VisionKind`، القراءات، `VisionReadingParser` (JSON + سطر) |
| `domain/vision/VisionLabBinder.kt` | الكتابة في `ClinicalCaseInput` بقواعد الثلاث أعلاه |
| `data/remote/vision/ClinicalImageCompressor.kt` | bounds-decode ⇒ `inSampleSize` ⇒ EXIF ⇒ سلم جودة 85→45 |
| `ui/vision/VisionCaptureController.kt` | آلة حالات واحدة لأربع وظائف + `rememberVisionCaptureController` |
| `ui/vision/VisionCaptureButtons.kt` | الأزرار وبطاقة المختبر ونافذة النتيجة |
| `verification/VisionStructuredReaderCheck.kt` | **83** تأكيداً تنفيذياً + فحوص توصيل |
| `docs/REPORT_PR018.md` | هذا الملف |

**معدّلة (7):** `ui/screens/CaseAnalyzerTab.kt` · `ui/screens/ClinicalIntelligenceScreen.kt` · `ui/components/AlQahwiAssistantSection.kt` · `domain/labs/LabReportReader.kt` · `ui/labs/LabScanController.kt` · `app/build.gradle.kts` · `cloudflare-worker/src/gateway.js` · `verification/UpdateCheckerCheck.kt` · `verification/StubModels.kt` · `verification/run_all_checks.sh` · `docs/gate_hashes.txt`.

## 5. لماذا الـlaunchers في الشاشة لا في البطاقة

الدرس مسجَّل من PR-004: `rememberLauncherForActivityResult` داخل عنصر `LazyColumn` يُفكّ عندما يخرج العنصر من الشاشة، فتعود الصورة إلى لا أحد. لذا `rememberVisionCaptureController` يُنشأ في `ClinicalIntelligenceScreen` فوق القائمة، ويمرّر إلى تبويب المحلّل وإلى المساعد.

## 6. جدول التحقق

| الفحص | النتيجة |
|---|---|
| `VISION-STRUCT` (جديد) | يُشغَّل في CI مع بقية الحزمة |
| `LABSCAN`، `VISION`، `UPDATE` | بلا تغيير في العقد؛ أُضيف فقط ربط النسخة 1.6.0 |
| `GATEWAY-PURE` | 125/125 (محلياً) |
| `SHA-256 GATE FILES` | 14/14 (محلياً) — `app/build.gradle.kts` أعيد تثبيته وحده |
| `API AUDIT` | PASSED (محلياً) |

## 7. ما لم يتغيّر بقصد

* `cloudflare-worker/src/gateway.js`: تغيّر **رقم النسخة وملاحظات الإصدار فقط**؛ لا مسار ولا عقد ولا طبقة Fouda.
* `JournalDatabase.kt`: `version = 3`.
* `AndroidManifest.xml`: بلا صلاحية كاميرا (التصوير عبر تطبيق الكاميرا النظامي و`FileProvider` القائم) وبلا صلاحية تخزين (منتقي الصور).
* `ClinicalVisionClient.kt`: نفس النقطة، نفس الحد 5MB، صورة واحدة، نفس أظرفة الفشل.
* الإصدار: APK يبقى تحت 38MB (لا تبعية جديدة أُضيفت: `HttpURLConnection`، `BitmapFactory`، `Matrix`، `org.json`).

## 8. الإرجاع

`git revert <merge-commit>`: يعيد 1.5.2، ويزيل الأزرار الثلاثة، ويعيد `LabReportReader` قارئاً وحيداً. لا هجرة قاعدة بيانات ولا تغيير مخطط ⇒ لا فقدان بيانات محفوظة.
