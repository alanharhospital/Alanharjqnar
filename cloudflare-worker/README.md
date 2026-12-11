# بوابة الأنهار السريرية — Al-Anhar Clinical Gateway

نسخة مُصدرّة للبوابة: Worker واحد يخدم الواجهة التفاعلية والاستشارة، بنفس عقد التطبيق
`POST {"prompt": "..."}`.

A single Cloudflare Worker that serves both the interactive simulator (`GET /`) and the clinical
consultation endpoint (`POST /`). Source of truth for the clinical mandate, the section headings, the
reference templates and the CORS policy is `gateway.js`; everything else is a thin shell around it.

---

## ما تم إصلاحه (What was broken, and what fixes it)

| العرض | السبب | الإصلاح | أين |
|---|---|---|---|
| نص مقطوع في منتصف الجملة («أرتيسونات: يمكن أن يُست…») | ميزانية توليد صغيرة جداً | `max_tokens: 2048` | `gateway.js` — `INFERENCE` |
| الإجابة نفسها تعطي 2.4 ثم 2.0 ملغم/كغم | عشوائية عالية | `temperature: 0.2` | `gateway.js` — `INFERENCE` |
| الكلوروكين مقترحاً للملاريا الشديدة | لا حظر صريح | حظر في التوجيه + بروتوكول القسم الأول ثابت في الكود | `SYSTEM_PROMPT`, `localProtocolBlock` |
| طلب ABG وصورة صدر لكل حالة | لا شرط سريري | يُطلبان فقط عند SpO2 < 92% أو ضائقة موثقة | `SYSTEM_PROMPT`, `NO_ROUTINE_IMAGING_AR` |
| فشل الطلب من متصفح | لا `Access-Control-Allow-Origin` | CORS `*` على **كل** استجابة (HTML، JSON، 404، 405، 204) | `CORS_HEADERS` |
| روابط مراجع قد تُختلق | النموذج يكتب القسم الثالث | القسم الثالث **يُبنى في الخادم** من قوالب ثابتة | `referencesSection` |
| عنوان قسم مختلف عن المطلوب | نموذج يعيد التسمية | العناوين الثلاثة ثوابت، لا يكتبها النموذج | `SECTIONS` |

**قرار التصميم الجوهري:** القسمان الأول والثالث يكتبهما الخادم، والنموذج يكتب القسم الثاني فقط.
السبب أن جرعة يكتبها النموذج في «بروتوكول المستشفى» هي جرعة لا يعرفها أحد، ورابطاً يكتبه النموذج هو
رابط غير موثّق. وأثر جانبي مرغوب: توليد مقطوع لا يستطيع حذف عنوان أو مرجع لأنهما ليسا ملكه.

---

## التحقق محلياً (verification, no account needed)

```bash
cd cloudflare-worker
npm install                       # miniflare only; the Worker itself has no dependencies
node verify-local.mjs             # 28 checks — pure handler, injected model, no network
node verify-runtime.mjs           # 9 checks — worker.js inside real workerd
node serve-local.mjs 8787         # then curl it, or open the page
```

`verify-local.mjs` executes the handler for real — status codes, headers, JSON envelope, and the
assembled Arabic text — including a stand-in that reproduces the reported truncation
(`usage.completion_tokens: 2048` with an unterminated sentence) so the detector is tested on the
failure that actually happened.

`verify-runtime.mjs` runs the same code under **workerd** via Miniflare, because Node and workerd
differ on `Request`, `Response` and module resolution. Only `env.AI` is substituted; there is no
Workers AI emulator without an account.

Latest run:

```
GATEWAY VERIFY PASSED (28 passed, 0 failed)
RUNTIME VERIFY PASSED  (9 passed, 0 failed)
answer 2241 chars, 9 ms round-trip in workerd   ← gateway overhead, not model latency
```

---

## النشر (deploy — one command)

The Worker name in `wrangler.toml` is `alanhar-ai-gatewaya`, the name that produces the existing
hostname, so deploying **replaces the dashboard-edited script in place**: the APK's baked-in endpoint
does not change and no app rebuild is needed.

```bash
cd cloudflare-worker
npx wrangler login      # once, on a machine that owns the account
npx wrangler deploy     # prints the deployed URL — check it matches AIProviderModels.kt:38
```

Requires a Cloudflare account with Workers AI enabled. That is the one step this repository cannot do
for you: there are no Cloudflare credentials in the build environment, and `wrangler` is not installed
there. Nothing else is pending.

---

## واجهة التشغيل (API)

| Route | Method | Returns |
|---|---|---|
| `/` , `/index.html` , `/simulator` | GET | the simulator (self-contained HTML, RTL, no CDN) |
| `/health` | GET | `{status, model, modelId, inference:{max_tokens,temperature}, sections}` |
| `/` , `/api` , `/ask` | POST | `{response, status:"success", model:"llama-3.3-70b-instruct", truncated, latency_ms, condition, references}` |
| any | OPTIONS | `204` + CORS |

Errors keep the same envelope with `status: "error"` and an Arabic sentence a clinician can act on:
`400` bad JSON / empty prompt, `413` over 20 000 chars, `502` model failed or empty, `503` AI binding
missing, `504` generation exceeded 38 s. The app's 40 s read timeout is never reached.

```bash
curl -s -X POST http://127.0.0.1:8787/ \
  -H 'Content-Type: application/json; charset=utf-8' \
  -d '{"prompt":"ملاريا منجلية شديدة بعد عودة من غرب أفريقيا، SpO2 97%، ما الخط الأول وجرعته؟"}' \
  | python3 -m json.tool
```

---

## ملاحظات للصيانة (maintenance notes)

- **Latency:** `MODEL_ID` is a Worker variable, not a constant. `@cf/meta/llama-3.3-70b-instruct-fp8-fast`
  is the same model served roughly twice as fast — change the variable, redeploy, no code edit. The JSON
  `model` field stays `llama-3.3-70b-instruct` either way, because that is what the app displays.
- **Cold starts:** one module, no KV/D1/Durable Objects/queues, no secrets, no `await` before the
  handler returns — the binding is the only resource.
- **Clinical edits:** a dose change is a change to `localProtocolBlock` in `gateway.js`. It shows up in
  a diff, which is the point: hospital policy should be reviewable as source, not as model behaviour.
- **Zero Android impact:** no file under `app/` is touched by this directory.
  `bash verification/run_all_checks.sh` still reports `GATE-HASHES 14/14 OK` and Room `version = 3`.
