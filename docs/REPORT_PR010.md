# PR-010 — السؤال يصل، ويغلب على أي حالة قديمة

**العَرَض:** سؤال عن التهاب السحايا يعود بإجابة ما قبل التسمم الحملي (Preeclampsia) — «حالة توليد جاهزة»
بدل جواب السؤال. وطلب يحمل السؤال في `query` كان يُرفض بـ400.

## ١. الحقيقة الكاملة وراء «Preeclampsia لكل سؤال»

كان هناك سببان لا سبب واحد، وأحدهما في التطبيق لا في الـWorker:

| # | السبب | الدليل |
|---|---|---|
| أ | **مستخرِج الطلب** لم يعرف إلا `prompt` و`messages` و`question`، فأي `query`/`input`/`text`/`q` كان 400 | إعادة إنتاج: `{query: "…السحايا…"}` ⇒ 400 |
| ب | **السياق الملزم للحالة** كان يسبق السؤال ويصف نفسه `authoritative`: تبويب المساعد يرث متلازمة محلّل الحالات (مثلاً `PREECLAMPSIA`)، فيُبنى الطلب كـ«Syndrome: PREECLAMPSIA + أدوية + بروتوكول» ثم السؤال في آخر سطر | النموذج يجيب الجزء الأعلى صوتاً |

السبب (ب) هو ما جعل الإجابة تبدو «مكتوبة مسبقاً»: أول 2 كيلوبايت تقول «ما قبل التسمم الحملي، كبريتات
المغنيسيوم، توليد»، والسؤال في السطر الأخير. و`GroundedCaseContext` القديم كان أسوأ: يأمر النموذج
بالرفض إذا لم تغطِّ الحالة السؤال.

## ٢. الـWorker: مستخرج شامل + قاعدة حسم

```js
// الترتيب مقصود، وهو ترتيب الموجز نفسه:
//   1. prompt                    — المتصل يخاطب هذه البوابة مباشرة
//   2. messages[آخر رسالة user]  — محادثة حقيقية، وأولى من الحقول المفردة (بقايا قديمة تُهمَل)
//   3. question · query · input · text · message · content · q
extractQuestion(payload)
```

- يقبل أيضاً `{message:{content}}`، و`{content:[{type:"text",text}]}` (أجزاء OpenAI)، و`messages` التي
  لا تحوي دور `user` (يكمل آخر رسالة)، و`payload` نصّاً صريحاً.
- الطلب الخالي من سؤال يردّ 400 يسمّي الحقول المقروءة: `accepted_fields` + نص «prompt · question · query …».
- **`question_echo`** في كل استجابة (أول 200 محرف من السؤال): أرخص دليل ممكن على أن السؤال لم يُهمَل.
- **قاعدة الحسم** في دستور النظام (`SYSTEM_PROMPT`): «أجب عن سؤال الطبيب المذكور في نهاية الطلب… إذا
  مرّر الطلب سياق حالة وكان السؤال عن مرض آخر فتجاهل السياق كلياً… ولا تُعِد أي إجابة محفوظة أو مثال».
- الأقسام الأربعة مضمونة بنيوياً: فقرة واحدة من النموذج تعود بأربعة عناوين (الفحص يثبت ذلك على
  البوّابتين `/ask` و`/v1/chat/completions`).

## ٣. التطبيق: السياق يصير «استشارياً» عندما لا يخصّ السؤال

`AssistantPromptBuilder.mentionsContext(question, context)` — فحص لفظي لا تصنيفي: يجب أن يحوي **السؤال**
كلمة تُعرّف الظرف (معرّف المتلازمة، اسم دواء، خطوة بروتوكول).

- مطابق ⇒ `=== CASE CONTEXT (authoritative, offline) ===` كما كان.
- غير مطابق ⇒ `=== CASE CONTEXT (advisory — may belong to a different case) ===` + سطر يصرّح بأن السؤال
  قد يكون عن شيء آخر. **لا حذف**: سؤال متابعة قصير («وما الجرعة؟») يظل يحمل سياقه، لكنه يتوقف عن
  ادّعاء السلطة.
- `questionWinsRule` تُضاف في الحالتين، بعد كتلة السياق وقبل السؤال.
- **القسم الأول** في الشاشة يقرأ نفس الشرط: بطاقات المتلازمة الملزمة تُعرض فقط إذا كان السؤال عنها؛ وإلا
  فالقسم الأول هو إجابة المخزون المحلي. (كانت بطاقات التوليد تُطبع فوق إجابة السحايا.)
- `GroundedCaseContext` القديم نال المعالجة نفسها، وأُزيل أمر «ردّ بجملة الرفض».

## ٤. الثوابت

Room `version = 3` · `GATE-HASHES 14/14` · بنية الأقسام الأربعة بلا تغيير · لا جديد في الحزم (لا تبعية
جديدة: كل شيء داخل ملفات موجودة، فحجم APK لا يتغيّر بهذا الـPR).

## ٥. التحقق

```
$ ./verification/run_all_checks.sh
  ASSISTANT      ASSISTANT SCREEN CONTRACT PASSED     # 15 فحصاً جديداً: demoted/authoritative/Section 1
  CLOUDFLARE     CLOUDFLARE GATEWAY CHECKS PASSED
  CAPSULE        CAPSULE READER CHECKS PASSED (229)
  WORKER-GATEWAY GATEWAY VERIFY PASSED (89)           # كانت 83: مصفوفة الحقول + الأقسام الأربعة + echo
ALL VERIFICATION SUITES PASSED
```

فحوص جديدة بالاسم: `the question is read from every field a caller might use` (١١ شكلاً)،
`precedence: prompt beats a stale query, and messages beat query too`،
`four quadrants are produced from a model reply that has none`، `prompt.mismatch.demoted`،
`section1.gated.by.context.match`، `worker.question.wins.rule`.

**مسبار حيّ جديد** في `smoke-live.mjs`: يسأل الـWorker الحيّ سؤال السحايا ويشترط أربعة أقسام + أنه
يتناول السحايا/السيفترياكسون + أنه **لا** يذكر تسمم الحمل أو المغنيسيوم. أي أن هذا الانحدار بعينه صار
مُقاساً في كل نشر.
