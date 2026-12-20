# PR-019 — تقرير التنفيذ والمسبار الحيّ

**الفرع:** `arena/133d409d-alanharjqnar` · **PR:** #13 · **التاريخ:** 2026-12-20 (UTC)

## 1. ما صار حياً

الـworker: `alanhar-ai-gatewaya` ⇒ `https://ai.alanharhospital.com` (النشر: run `50563981544`، نجاح).

`GET /health` يحمل الآن:

```json
"calculators": ["rsbi","pf_ratio","pbw_tidal","driving_pressure","gcs","curb65","wells_dvt","wells_pe","apgar","child_pugh","meld","chads"],
"localProtocols": [{"id":"ards-lung-protective"},{"id":"ventilation-weaning"}],
"capsules": {"binding":true,"namespace":"1e136c1aee494a188a3b58557a819ebf","key":"icu_mechanical_ventilation_and_scores"},
"lungProtective": {"tidalMlPerKgPbw":6,"plateauMaxCmH2O":30,"drivingMaxCmH2O":15,"rsbiThreshold":105}
```

وكانون `critical` في الوثيقة نفسها صار يضم **Marino's The ICU Book — 4th**، **Egan's Fundamentals of Respiratory Care — 12th**، **ARDSNet (ARMA) — NEJM 2000 — 6 mL/kg PBW**، **Berlin — JAMA 2012**.

## 2. المسبار الحيّ (الطلب الحرفي في التوجيه)

```
POST /ask
{"prompt":"مريض ARDS على جهاز التنفس الصناعي، كيف اضبط حجم المد وجدول PEEP لحماية الرئة؟"}
```

النتيجة من الوركفلو `publish_icu_capsule` (run `50564077988`)، وسم الاختبار:

> **`12/12 — zero neurons, canon cited, capsule attached`**

| الفحص | النتيجة |
|---|---|
| HTTP 200 | ✅ |
| `answer_source == "local-protocol"` | ✅ |
| `neurons_consumed == 0` | ✅ |
| `local_protocol == "ards-lung-protective"` | ✅ |
| Marino / Egan / ARDSNet / Berlin في النص | ✅ ✅ ✅ ✅ |
| القسم الرابع + 396 مل + جدول PEEP/FiO₂ | ✅ ✅ ✅ |
| `capsule.hit == true` | ✅ |

أي أن الإجابة تُبنى من ثوابت الخادم: **لا نداء على Workers AI ولا على Groq**، فـ0 neurons ليست ادعاءً عن فاتورة بل حقيقة عن مسار التنفيذ (الـ`runModel` لم يُستدعَ إطلاقاً).

## 3. الخزنة (KV) — الحالة الحقيقية

`GET /v1/capsules` بعد النشر:

```json
{"status":"ok","binding":true,"namespace_id":"1e136c1aee494a188a3b58557a819ebf",
 "keys":[" diabetes","hypertension"],
 "icu":{"present":false,"entries":10,"highlights":4,"source":"bundle","effective":true},
 "bundle":{"sha256":"a07158eb6d1dc165273db1d951cf8ced1fc8a34d392a527517ea7eacc97ffb44","entries":10}}
```

- **الربط حقيقي:** العامل يقرأ الخزنة فعلاً — المفتاحان الموجودان فيها ظهرا في `keys`.
- **كبسولة العناية المركزة لم تُزرع بعد:** `present:false`. سببها الوحيد أن مستودع GitHub لا يحمل `CF_ACCOUNT_ID`/`CF_API_TOKEN`، فخطوة الرفع تنتهي بـexit 2 (بعد أن تتحقق من الملف محلياً وتقول أي سرّ ناقص، وتفشل بدل أن تخضرّ كذباً).
- **لكن الكبسولة فعّالة الآن** (`effective:true`, `source:"bundle"`): المحرّك يقرأ KV أولاً ويسقط إلى نسخة مصرفة من ملف الـAPK نفسه، وبصمة sha256 مطابقة للملف (10 مدخلات).

**لإتمام الزرع** (أمر واحد بعد إضافة السرّين `CF_ACCOUNT_ID` و`CF_API_TOKEN` بصلاحية Workers KV Storage: Edit):

```bash
gh workflow run publish_icu_capsule.yml --ref main
# أو عند أي تغيير في ملف الكبسولة، يعمل تلقائياً
```

وبعدها يتحوّل `source` إلى `"kv"` و`present` إلى `true` بلا تغيير كود — السكربت يعيد قراءة المفتاح ويقارن byte-for-byte قبل أن يقول VERIFIED.

## 4. التحقق المحلي

| البوابة | النتيجة |
|---|---|
| `node verify-gateway.mjs` | 137 passed / 0 failed (12 تأكيداً جديداً لـPR-019) |
| `node verify-edge.mjs` | 67 passed / 0 failed |
| `python3 verification/autonomous_sync_check.py` | 82 فحصاً |
| `./verification/run_all_checks.sh` | ALL VERIFICATION SUITES PASSED |
| `docs/gate_hashes.txt` | 18/18 OK |

## 5. ما لم يتغيّر (ثوابت)

- `room version = 3` مقفول · `versionCode 4 / "1.6.0"` دون تغيير (لا APK جديد في هذا الـPR).
- APK الحالي: 36,994,703 بايت < 38,000,000.
- لا كلمة `fouda` / `student note` / `ملاحظات طلابية` في أي كبسولة.
- `CALCULATORS` من 9 ⇒ 12، والمعرّفات التسعة الأصلية لا تزال مؤكَّدة نصاً في التست.
