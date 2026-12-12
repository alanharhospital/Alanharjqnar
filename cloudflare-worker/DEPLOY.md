# النشر التلقائي — Automatic deployment

> Cloudflare Worker يُنشر آلياً عند كل ضغطة على `main`. الملف: `.github/workflows/deploy-worker.yml`.

## ١. المسار

```
npm ci  →  npm run verify  →  wrangler deploy  →  فحص الموقع الحيّ
```

الترتيب ليس تفصيلاً: **النشر لا يُنفَّذ إن فشل التحقق**، لأن بوابة تُنشر بجرعة خاطئة أو بلا CORS أسوأ من
بوابة لا تُنشر. والفحص النهائي هو ما يحوّل «تم الرفع» إلى «الموقع يجيب» — وهو الادّعاء الوحيد الذي يستحق
الكتابة.

## ٢. ما يحتاجه المستودع

| الاسم | إلزامي | الغرض |
|---|---|---|
| `CLOUDFLARE_API_TOKEN` | ✅ | صلاحيتان: **Account → Workers Scripts → Edit** و**Account → Workers AI → Read** |
| `CLOUDFLARE_ACCOUNT_ID` | اختياري | لازم فقط إن كان الرمز يرى أكثر من حساب |

الرمز يُستخدم على مستوى خطوة واحدة (Deploy) ولا يُطبع أبداً؛ السجلات تُظهر طوله فقط.

## ٣. تشغيل يدوي

Actions → **Deploy Clinical Gateway** → *Run workflow*. يُشغَّل تلقائياً أيضاً عند أي تعديل تحت
`cloudflare-worker/` على `main`.

## ٤. عند الفشل

| الرسالة | المعنى | الإصلاح |
|---|---|---|
| `DEPLOY BLOCKED … CLOUDFLARE_API_TOKEN is empty` | السر غير موجود أو غير مرئي لهذا السرف | أضفه في Settings → Secrets and variables → Actions |
| `CLOUDFLARE … Authentication error` | الرمز بلا صلاحية Workers Scripts:Edit، أو لحساب آخر | أعد إنشاء الرمز بالصلاحيتين أعلاه |
| `LIVE … POST returned 200 without the expected content` | النشر نجح والبريد لا يجيب بالعقد | اقرأ `answer.json` في السجل |

**الفشل لا يترك نسخة نصف منشورة:** كلاودفلير يحتفظ بالسكربت القديم حتى ينجح الرفع الجديد.

## ٥. ماذا يفحص الموقع الحيّ بعد النشر

- `GET /health` → 200 و`status:"ok"`.
- `GET /` → 200، ويحتوي العنوان العربي المفروض.
- `POST /` بسؤال ملاريا شديدة → 200، وفيه **الأقسام الأربعة**، وجرعة **2.4**، وروابط حيّة.

هذه الثلاثة هي ما يفعله التطبيق والمتصفح فعلاً، لا اختبار تخليقي.
