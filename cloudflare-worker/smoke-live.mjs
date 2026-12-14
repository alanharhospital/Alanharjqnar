#!/usr/bin/env node
/**
 * Smoke-tests a *deployed* gateway over the real network.
 *
 * Distinct from `verify-gateway.mjs` and `verify-runtime.mjs`: those execute the code locally with an
 * injected model, which proves the logic. This one proves the thing a patient's app will hit — that the
 * deployed Worker answers, with the real model, within the contract:
 *
 *   GET  /health  → 200 and status:"ok"
 *   GET  /        → 200, mandated Arabic branding, self-contained page
 *   POST /        → 200, four sections, the pinned artesunate dose, live references
 *   OPTIONS /     → 204 with CORS
 *
 * Usage:  node smoke-live.mjs https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev
 *
 * Exit 0 = the gateway is live and contract-compliant, 1 = it is not, 2 = bad invocation.
 */

const base = (process.argv[2] || "").replace(/\/+$/, "");
if (!/^https?:\/\//.test(base)) {
  console.error("usage: node smoke-live.mjs https://<worker>.<account>.workers.dev");
  process.exit(2);
}

const MALARIA_Q =
  "مريض 34 سنة عاد من غرب أفريقيا، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20، لا ضيق نفس. " +
  "التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟";

const SECTIONS = [
  "[القسم الأول: التقييم السريري والتشخيص التفريقي الشامل]",
  "[القسم الثاني: الخطة العلاجية والجرعات الحسابية الدقيقة]",
  "[القسم الثالث: الاستقصاءات وترشيد الفحوصات الطبية ومنع الهدر]",
  "[القسم الرابع: المراجع المعتمدة وروابط الأدلة السريرية الحية]",
];

let failures = 0;
const ok = (msg) => console.log(`PASS ${msg}`);
const bad = (msg) => {
  failures += 1;
  console.log(`FAIL ${msg}`);
  // Republished as an annotation by the workflow, because run logs are not downloadable.
  console.log(`::error title=LIVE::${msg}`);
};

async function timed(fn) {
  const t0 = Date.now();
  const value = await fn();
  return { value, ms: Date.now() - t0 };
}

console.log(`Smoke-testing ${base}\n`);

// ---------------------------------------------------------------- /health
try {
  const { value: res, ms } = await timed(() => fetch(`${base}/health`, { headers: { Accept: "application/json" } }));
  const body = await res.json().catch(() => null);
  if (res.status !== 200 || !body || body.status !== "ok") {
    bad(`/health returned HTTP ${res.status}`);
  } else {
    ok(
      `/health 200 in ${ms} ms — ${body.conditions} conditions, ${body.specialties.length} specialties, ` +
        `max_tokens ${body.inference.max_tokens}, pinned ${JSON.stringify(body.protocolPinned)}`
    );
    if (res.headers.get("access-control-allow-origin") !== "*") bad("/health is missing CORS *");
    else ok("/health carries Access-Control-Allow-Origin: *");
    if (body.inference.max_tokens !== 2048 || body.inference.temperature !== 0.2) {
      bad(`inference parameters drifted: ${JSON.stringify(body.inference)}`);
    } else {
      ok("inference parameters are 2048 / 0.2");
    }
  }
} catch (err) {
  bad(`/health unreachable: ${err.message}`);
}

// ---------------------------------------------------------------- GET / (browser)
// The Accept header is not decoration here: `GET /` now negotiates, and a browser says text/html.
// Fetching without it asks for JSON and correctly gets the status document — the failure this check
// reported ("missing the hospital line") was the check modelling curl, not a browser.
try {
  const { value: res, ms } = await timed(() =>
    fetch(`${base}/`, { headers: { Accept: "text/html,application/xhtml+xml,*/*;q=0.8" } }));
  const html = await res.text();
  if (res.status !== 200) bad(`GET / returned HTTP ${res.status}`);
  else if (!html.includes("المساعد القحوي: الاستشاري السريري في إجابتك الطبية")) bad("GET / is missing the mandated title");
  else if (!html.includes("مستشفى الأنهار التخصصي")) bad("GET / is missing the hospital line");
  else if (!/Grounded &amp; Active|Grounded & Active/.test(html)) bad("GET / is missing the status badge");
  else ok(`GET / 200 in ${ms} ms — ${html.length} bytes, branding and badge present`);

  const external = (html.match(/https?:\/\/(?!pubmed|www\.ncbi|www\.who|www\.sccm|diabetesjournals|kdigo)[^\s"']+/g) || []);
  if (external.length) bad(`the page pulls external assets: ${external.slice(0, 3).join(", ")}`);
  else ok("the page is self-contained (no external assets)");
} catch (err) {
  bad(`GET / unreachable: ${err.message}`);
}

// ---------------------------------------------------------------- GET / (client)
// The same URL must serve a machine a machine-readable document, or the Android badge cannot turn green.
try {
  const res = await fetch(`${base}/?json=true`);
  const ct = res.headers.get("content-type") || "";
  const doc = await res.json();
  if (res.status !== 200) bad(`GET /?json=true returned HTTP ${res.status}`);
  else if (!/application\/json/.test(ct)) bad(`GET /?json=true content-type is ${ct}`);
  else if (doc.status !== "ok") bad(`GET /?json=true status is ${doc.status}`);
  else if (doc.available === false) bad("GET /?json=true reports unavailable");
  else if (!/-fp8-fast$/.test(doc.modelId || "")) bad(`GET /?json=true modelId is ${doc.modelId}`);
  else ok(`GET /?json=true 200 — status=${doc.status} available=${doc.available} model=${doc.modelId}`);
} catch (err) {
  bad(`GET /?json=true is not JSON: ${err.message}`);
}

// ---------------------------------------------------------------- POST /v1/chat/completions
// The path the app's OpenAI tier calls. On 2026-12-13 this answered 405 on the deployed Worker while the
// app was already pointing here — so the live smoke test asks the question in the app's own shape.
try {
  const res = await fetch(`${base}/v1/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
    body: JSON.stringify({ messages: [{ role: "user", content: "ما جرعة الباراسيتامول لطفل 12 كغم؟" }] }),
  });
  const d = await res.json();
  const text = d && d.choices && d.choices[0] && d.choices[0].message && d.choices[0].message.content;
  if (res.status !== 200) bad(`POST /v1/chat/completions returned HTTP ${res.status}`);
  else if (!text || !text.length) bad("POST /v1/chat/completions returned no choices[0].message.content");
  else if (d.object !== "chat.completion") bad(`POST /v1/chat/completions object=${d.object}`);
  else if (text !== d.response) bad("POST /v1/chat/completions: choices[0] and .response disagree");
  else ok(`POST /v1/chat/completions 200 — ${text.length} chars, OpenAI envelope consistent`);
} catch (err) {
  bad(`POST /v1/chat/completions failed: ${err.message}`);
}

// ---------------------------------------------------------------- GET /capsules/{key}
// Since PR-009 a missing store is no longer an error the tablet has to render: the route answers 200
// either with a stored capsule or with the provisional fallback, and the fallback must be marked.
try {
  const res = await fetch(`${base}/capsules/malaria`, { headers: { Accept: "application/json" } });
  const d = await res.json();
  const provisional = res.headers.get("x-capsule-provisional") === "true" || d.provisional === true;
  if (res.status !== 200) bad(`GET /capsules/malaria returned HTTP ${res.status}`);
  else if (provisional && (d.quadrant_2_dosing?.items?.length ?? 0) > 0) {
    bad("provisional capsule carries doses — a fallback must never dose");
  } else if (provisional) ok("GET /capsules/malaria 200 provisional — route live, no store bound yet");
  else ok(`GET /capsules/malaria 200 — published capsule (${d.key || "doc"})`);
} catch (err) {
  bad(`GET /capsules/malaria failed: ${err.message}`);
}

// ---------------------------------------------------------------- POST / with messages (compat)
// The older envelope must keep working: the simulator page and shared links post here.
try {
  const res = await fetch(`${base}/`, {
    method: "POST",
    headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
    body: JSON.stringify({ messages: [{ role: "user", content: "ما جرعة الباراسيتامول لطفل 12 كغم؟" }] }),
  });
  const d = await res.json();
  const text = d && d.choices && d.choices[0] && d.choices[0].message && d.choices[0].message.content;
  if (res.status !== 200) bad(`POST messages returned HTTP ${res.status}`);
  else if (!text || !text.length) bad("POST messages returned no choices[0].message.content");
  else if (text !== d.response) bad("POST messages: choices[0] and .response disagree");
  else ok(`POST messages 200 — ${text.length} chars, dual envelope consistent`);
} catch (err) {
  bad(`POST messages failed: ${err.message}`);
}

// ---------------------------------------------------------------- a question that used to be ignored
// The field report: a meningitis question came back as the bound obstetrics case. This asks the live
// Worker a question that shares nothing with the simulator's fixtures and checks the answer is about
// what was asked. It is the only probe here whose *subject* is asserted, not just its shape.
try {
  const res = await fetch(`${base}/v1/chat/completions`, {
    method: "POST",
    headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
    body: JSON.stringify({
      query: "طفل 4 سنوات بحمى وتيبس رقبة، أشتبه بالتهاب السحايا الجرثومي. ما الجرعة الأولى؟",
    }),
  });
  const d = await res.json();
  const text = (d && d.choices && d.choices[0] && d.choices[0].message && d.choices[0].message.content) || "";
  const headings = ["القسم الأول", "القسم الثاني", "القسم الثالث", "القسم الرابع"].filter((h) => text.includes(`[${h}`));
  if (res.status !== 200) bad(`meningitis query returned HTTP ${res.status}`);
  else if (headings.length !== 4) bad(`meningitis query returned ${headings.length}/4 quadrants`);
  else if (!/سحايا|meningitis|سيفترياكسون|ceftriaxone/i.test(text)) {
    bad("meningitis query was answered without addressing meningitis");
  } else if (/تسمم الحمل|preeclamp|eclampsia|مغنيسيوم|magnesium sulfate/i.test(text)) {
    bad("meningitis query leaked an obstetrics case (preeclampsia/eclampsia)");
  } else ok(`meningitis query 200 — ${text.length} chars, 4 quadrants, on-topic, no obstetrics leak`);
} catch (err) {
  bad(`meningitis query failed: ${err.message}`);
}

// ---------------------------------------------------------------- OPTIONS
try {
  const res = await fetch(`${base}/`, { method: "OPTIONS" });
  const methods = res.headers.get("access-control-allow-methods") || "";
  if (res.status !== 204 || !methods.includes("POST")) bad(`OPTIONS returned ${res.status} / ${methods}`);
  else ok("OPTIONS 204 with POST allowed");
} catch (err) {
  bad(`OPTIONS failed: ${err.message}`);
}

// ---------------------------------------------------------------- POST — the real consultation
try {
  const { value: res, ms } = await timed(() =>
    fetch(`${base}/`, {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
      body: JSON.stringify({ prompt: MALARIA_Q }),
    })
  );
  const raw = await res.text();
  let body = null;
  try { body = JSON.parse(raw); } catch { /* reported below */ }

  if (res.status !== 200 || !body) {
    bad(`POST / returned HTTP ${res.status}: ${raw.slice(0, 200)}`);
  } else if (body.status !== "success" || typeof body.response !== "string") {
    bad(`POST / envelope is wrong: ${raw.slice(0, 200)}`);
  } else {
    ok(`POST / 200 in ${ms} ms — ${body.response.length} chars, model ${body.model}, truncated=${body.truncated}`);
    console.log(`     latency_ms (worker-reported): ${body.latency_ms}`);

    const missing = SECTIONS.filter((h) => !body.response.includes(h));
    if (missing.length) bad(`missing sections: ${missing.join(" | ")}`);
    else ok("all four mandated sections present");

    if (!/2\.4\s*ملغم\/كغم/.test(body.response)) bad("artesunate 2.4 mg/kg is not in the answer");
    else ok("artesunate 2.4 mg/kg present");

    if (!body.response.includes("0 و12 و24")) bad("the 0/12/24 schedule is missing");
    else ok("0/12/24 schedule present");

    const refs = body.references || [];
    const goodHosts = refs.every((r) => /^https:\/\/(pubmed\.ncbi\.nlm\.nih\.gov|www\.ncbi\.nlm\.nih\.gov|www\.who\.int|www\.sccm\.org|diabetesjournals\.org|kdigo\.org)\//.test(r.url));
    if (!refs.length || !goodHosts) bad(`reference hosts are wrong: ${JSON.stringify(refs.mjs || refs)}`);
    else ok(`${refs.length} reference links, all on verified hosts`);

    if (res.headers.get("access-control-allow-origin") !== "*") bad("POST is missing CORS *");
    else ok("POST carries Access-Control-Allow-Origin: *");

    if (ms > 40_000) bad(`POST took ${ms} ms — past the app's 40 s read timeout`);
    else ok(`round-trip ${ms} ms — inside the app's 40 s timeout`);

    console.log("\n----- answer (first 900 chars) -----");
    console.log(body.response.slice(0, 900));
    console.log("------------------------------------\n");
  }
} catch (err) {
  bad(`POST failed: ${err.message}`);
}

console.log(failures === 0 ? "LIVE GATEWAY PASSED" : `LIVE GATEWAY FAILED (${failures})`);
process.exit(failures === 0 ? 0 : 1);
