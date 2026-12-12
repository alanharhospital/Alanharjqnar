# النشر التلقائي — Automatic deployment

> **الحالة: مُنشَر ويعمل.** الرابط الحيّ: <https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/>

Cloudflare Worker يُنشر آلياً عند كل ضغطة على `main` تحت `cloudflare-worker/`.
الملف: `.github/workflows/deploy-worker.yml`.

## ١. المسار

```
npm ci  →  npm run verify  →  wrangler deploy  →  فحص الموقع الحيّ  →  حفظ الإجابة الحيّة
```

الترتيب مقصود: **النشر لا يُنفَّذ إن فشل التحقق**. وبعد النشر لا يُقبل «تم الرفع» دليلاً، بل تُستدعى
`/health` والصفحة واستشارة ملاريا كاملة، ويُكتب نص الإجابة الفعلي في ملخّص التشغيل.

## ٢. الأسرار

| الاسم | إلزامي | ملاحظات |
|---|---|---|
| `CLOUDFLARE_API_TOKEN` | ✅ | يحتاج **Account → Workers Scripts → _Edit_** (وليس Read) و**Account → Workers AI → _Read_** |
| `CLOUDFLARE_ACCOUNT_ID` | اختياري | يُكتشف تلقائياً بمطابقة subdomain `ammaralqhwi20`؛ لا حاجة لإضافته |

**الدرس المكلف:** صلاحية `Read` تمرّ في كل فحوص GET وتفشل فقط عند أول `POST /versions`، أي عند النشر.
لهذا أضفت مسبار كتابة غير مؤثّر (إعادة ضبط subdomain الحساب على قيمته الحالية) ليُظهر 403 فوراً بدل
انتظار فشل النشر.

## ٣. أخطاء حقيقية اكتشفها هذا المسار

| الخطأ | ما كان سيحدث بلا النشر الحقيقي |
|---|---|
| `@cf/meta/llama-3.3-70b-instruct` غير موجود (5007) | البوابة تُرجع 502 لكل سؤال. الصيغة المنشورة هي `-fp8-fast` |
| اختيار الحساب الأول من القائمة | النشر إلى حساب لا يملك العامل: «No access to the specified resource» |
| `wrangler 4` يطلب Node ≥ 22.19 | الفشل في خطوة النشر وحدها |
| لا `package-lock.json` | `npm ci` يفشل من الخطوة الثانية |

الدرس الجامع: **الاختبارات المحلية تحقن النموذج، فلا يسأل أي اختبار كلاودفلير عن نموذج.** ما يثبت
الصياغة هو النشر وحده، وما يثبت الجرعة هو الاختبار المحلي. الاثنان ضروريان.

## ٤. عند الفشل

| الرسالة | المعنى |
|---|---|
| `TOKEN MATRIX :: write-probe=403` | Workers Scripts = Read؛ غيّرها إلى Edit ثم `Update token` |
| `TOKEN MATRIX :: zones=200 … accounts=403` | الرمز مقيّد بمنطقة (zone) ولا ينشر Worker أبداً |
| `ACCOUNT ID NEEDED` | الرمز يرى عدة حسابات ولا أحدها يملك العامل؛ أضف `CLOUDFLARE_ACCOUNT_ID` |
| `LIVE :: … No such model` | معرّف النموذج غير منشور؛ راجع `node list-models.mjs <account-id>` |

كل تشغيل يطبع مصفوفة الصلاحيات عند أي فشل، فلا حاجة لقراءة سجل غير قابل للتنزيل.
