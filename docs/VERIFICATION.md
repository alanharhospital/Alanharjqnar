# Pre-download verification — Cloudflare Worker and the clinical engine

This page answers two questions a clinician or an engineer asks *before* installing an APK:

1. **Is the hospital's AI gateway answering right now?** (network, outside the app)
2. **Does the whole clinical engine behave correctly on a malaria case?** (logic, inside the app)

Neither requires the APK. Both are repeatable.

---

## 1. Is the Cloudflare Worker alive? — three ways

The APK sends exactly one field to one endpoint. Anything that can POST JSON can reproduce it.

```
ENDPOINT  https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/
METHOD    POST
HEADERS   Content-Type: application/json; charset=utf-8
          Accept: application/json
BODY      {"prompt": "<system contract + case/question>"}
```

There is **no API key, no bearer token, no App Check**. That is deliberate: it is the hospital's own
Worker, and it is the one tier that must work on a fresh install.

### 1a. From a terminal (the canonical probe)

```bash
cd <repository>
./verification/worker_preflight.sh
```

It prints the HTTP status, the latency, the first 400 bytes of the body, and one of:

| Output | Meaning |
|---|---|
| `PASS worker.answered (...)` | The Worker answered with a recognised envelope and non-empty text. |
| `FAIL worker.envelope` | HTTP 200, but the body carried no text — the Worker's own code/config problem. |
| `FAIL worker.http: 5xx` | The gateway is down or the Worker threw. |
| `FAIL worker.transport` | No route / TLS / DNS from where you ran it. |

Override the prompt or the endpoint:

```bash
PROMPT='ما جرعة الأرتيسونات في الملاريا الشديدة؟' ./verification/worker_preflight.sh
ENDPOINT=https://another-worker.workers.dev/ ./verification/worker_preflight.sh
TIMEOUT=60 ./verification/worker_preflight.sh
```

### 1b. From a browser dev-tools console (no tools to install)

Open any page **whose origin is not the Worker**, then in the console:

```js
fetch('https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/', {
  method: 'POST',
  headers: {'Content-Type': 'application/json; charset=utf-8', 'Accept': 'application/json'},
  body: JSON.stringify({prompt: 'State the first-line treatment and dose for severe falciparum malaria in one sentence.'})
}).then(r => r.text()).then(console.log)
```

A working gateway returns one of these shapes, all of which the APK accepts:

```json
{"response": "..."}                                        // Workers AI native
{"choices":[{"message":{"content":"..."}}]}                 // OpenAI-compatible
{"result":{"response":"..."}}  or  {"result":"..."}         // wrapped
{"text":"..."}  or  {"output":"..."}                        // flat
"..."                                                       // plain text
```

If the console shows a CORS error instead of a body, the request still reached the Worker — CORS is a
*browser* restriction and the app is not a browser. Confirm with 1a or 1c.

### 1c. From any REST client (Postman, Insomnia, curl)

```bash
curl -sS -i --max-time 40 \
  -X POST https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/ \
  -H 'Content-Type: application/json; charset=utf-8' \
  -H 'Accept: application/json' \
  --data-binary '{"prompt":"A 34-year-old man returns from West Africa with fever, rigors and confusion. Severe falciparum malaria is suspected. What confirms the diagnosis and what is the first-line treatment with its dose?"}'
```

CI runs 1a automatically on every build, in the `Live Worker pre-flight (advisory)` step. It is advisory
on purpose: a Cloudflare outage must not fail a build that is otherwise sound, but the doctor sees the
result attached to the run before downloading.

---

## 2. Does the clinical engine behave correctly?

```bash
bash verification/run_all_checks.sh
```

The `PREFLIGHT` line runs `verification/ClinicalPreflightCheck.kt` — a real JVM simulation of a malaria
case through the same code the phone runs. It asserts, among ~60 other things:

| Assertion | Why it matters |
|---|---|
| `plan.cloudflare.first` | The analyzer's first executed tier is Cloudflare even though `MainActivity` registers no Cloudflare provider. A plan whose head is Cloudflare is a request built for Cloudflare. |
| `plan.cloudflare.persists.without.map.entry` | Deleting Cloudflare from the composition root cannot make it unreachable. |
| `plan.unconstructible.reported` | A keyed tier the root forgot is reported in the failure text, not skipped in silence. |
| `budget.tier.above.transport` | 25 s tier ceiling > 20 s transport read. The transport's own timeout must be the one that fires. |
| `fatal.network.dns` | A DNS failure stops the cascade instead of costing four timeouts. |
| `malaria.suppresses.abg` / `malaria.suppresses.cxr` | No routine gas, no routine chest film — on a case with SpO₂ 97 %, RR 20, no gas entered. |
| `trigger.abg.on.hypoxia` / `trigger.abg.on.lactate` | …and both are demanded the moment a documented trigger exists, so the rule is alive rather than dead. |
| `malaria.giemsa` / `malaria.thick.and.thin` / `malaria.rdt` / `malaria.cbc.platelets` | The malaria bundle is the malaria bundle. |
| `differential.malaria.first` + `has.supporting/arguing.against` | A ranked differential that also states what argues against it. |
| `grounding.artesunate.2.4` / `prompt.carries.artesunate` | IV artesunate 2.4 mg/kg is quotable from the shipped Harrison monograph, with attribution, inside the prompt. |
| `prompt.carries.citation.contract` | The model is instructed to quote local material and forbidden to invent a PMID, DOI or dose. |
| `ingest.*` | A textbook dropped into `assets/clinical_knowledge/` reaches retrieval, is labelled with its own source, and never displaces the hospital's deck. |
| `links.none.forbidden` | No external link points at a WHO newsroom or fact-sheet page. |

**What the pre-flight deliberately does not claim:** that the Worker answered. There is no network in
CI. That is §1's job. The two halves are honest about which half they cover.

---

## 3. What the phone will show, and when

| Situation | Assistant badge | Section 1 | Section 2 |
|---|---|---|---|
| Worker answers | 🟢 `متصل وجاهز` | Local monograph if one matched, quoted | The model's synthesis |
| Worker answers, Groq used instead | 🟡 fallback tier | same | same |
| Worker unreachable | 🔴 + the gateway's own sentence | Local monograph if one matched | `تعذّر الاتصال… السبب: CLOUDFLARE: <class>: <message>` |
| Nothing attempted yet | 🟡 `لم تُستخدم البوابة الأساسية بعد` | — | — |

On the analyzer side, a dead network produces the hospital's own reference **plus** an explicit
diagnosis of the failure (`Why no cloud provider answered: …`), never a fabricated clinical impression.

---

## 4. Release budget

```bash
./verification/apk_size_gate.sh Al-Anhar-Journal.apk
```

Ceiling: **48,000,000 bytes (48.00 MB decimal)**, raised from 38.00 MB by PR-023 to carry the bundled
capsule decks. CI enforces it between the build and the publish step, so an over-budget APK is never
published. The original 35.30 MB ceiling existed only in a directive and was already exceeded by 12,852
bytes in the published asset — which is why the gate now lives in the job that uploads, and why the number
appears in exactly one place (`verification/apk_size_gate.sh`) that
`verification/CapsuleBindingCheck.kt` asserts.
