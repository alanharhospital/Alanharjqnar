#!/usr/bin/env node
/**
 * Executes the gateway — really, not by inspection.
 *
 * Every check below issues a `Request` through `handleRequest` and reads the actual `Response`: status,
 * CORS headers, JSON shape, and the assembled Arabic text. The model is injected, which is the whole
 * reason `gateway.js` takes a runner instead of reading `env.AI`:
 *
 *  - `fakeModel` returns a plausible Section-2 body, exactly as Workers AI would;
 *  - `truncatingModel` returns the reported failure verbatim ("أرتيسونات: يمكن أن يُست") with a usage
 *    block pinned at the token ceiling, so the truncation detector can be exercised on the one case that
 *    matters rather than assumed to work.
 *
 * No network, no Cloudflare account, no token. `node verify-local.mjs`.
 */

import assert from "node:assert/strict";
import {
  BRAND,
  INFERENCE,
  MODEL_LABEL,
  SECTIONS,
  SYSTEM_PROMPT,
  assembleAnswer,
  detectCondition,
  handleRequest,
  looksTruncated,
  referencesFor,
} from "./gateway.js";
import { SIMULATOR_HTML } from "./simulator.js";

let passed = 0;
const failures = [];

async function check(name, fn) {
  try {
    await fn();
    passed += 1;
    console.log(`PASS ${name}`);
  } catch (err) {
    failures.push(`${name}: ${err.message}`);
    console.log(`FAIL ${name} — ${err.message}`);
  }
}

const MALARIA_QUESTION =
  "مريض 34 سنة عاد من غرب أفريقيا، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20، لا ضيق نفس. " +
  "التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟";

const MODEL_BODY_AR =
  "**التقييم:** الصورة حمى عالية مع اختلاج بعد عودة من منطقة موبئة — الملاريا المنجلية الشديدة هي الأرجح.\n\n" +
  "1. الملاريا المنجلية الشديدة: يدعمها الحمى والاختلاج والسفر؛ ينفيها غياب المسحة (لم تُطلب بعد).\n" +
  "2. الإنتان: يدعمه الاختلاج والتسارع؛ ينفيه غياب بؤرة واضحة.\n\n" +
  "**الخطة:** مسحة جيمزا كثيفة ورقيقة مع RDT فوراً، وسكر الدم واللاكتات والكرياتينين.";

const fakeModel = async () => ({
  response: MODEL_BODY_AR,
  usage: { prompt_tokens: 900, completion_tokens: 120 },
});

/** Reproduces the reported failure and the ceiling it hit. */
const truncatingModel = async () => ({
  response: "الخطة: أرتيسونات: يمكن أن يُست",
  usage: { prompt_tokens: 900, completion_tokens: 2048 },
});

const failingModel = async () => {
  throw new Error("Workers AI: 3040 internal error");
};

const slowModel = () => new Promise(() => {}); // never resolves

function opts(overrides = {}) {
  return { simulatorHtml: SIMULATOR_HTML, runModel: fakeModel, ...overrides };
}

const post = (body) =>
  new Request("https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev/", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: typeof body === "string" ? body : JSON.stringify(body),
  });

// ---------------------------------------------------------------- 1. GET / serves the simulator
await check("GET / serves the interactive simulator as HTML", async () => {
  const res = await handleRequest(new Request("https://x.dev/", { method: "GET" }), opts());
  assert.equal(res.status, 200);
  const ct = res.headers.get("content-type") || "";
  assert.match(ct, /text\/html/);
  assert.equal(res.headers.get("access-control-allow-origin"), "*");
  const html = await res.text();
  assert.ok(html.includes(BRAND.title), "the mandated title must be in the page");
  assert.ok(html.includes("مستشفى الأنهار التخصصي"), "subtitle");
  assert.ok(html.includes("Llama-3.3-70B"), "model badge");
  assert.ok(html.includes("Grounded &amp; Active"), "the mandated status wording, present before JS runs");
  assert.ok(html.includes('dir="rtl"'), "RTL layout");
  assert.ok(!/cdn\.|fonts\.googleapis|unpkg|jsdelivr/i.test(html), "no external asset dependency");
});

await check("the simulator carries the three preset buttons", async () => {
  const res = await handleRequest(new Request("https://x.dev/", { method: "GET" }), opts());
  const html = await res.text();
  assert.ok(html.includes("علاج الملاريا الشديدة وجرعة الأرتيسونات"));
  assert.ok(html.includes("جرعة الباراسيتامول للأطفال"));
  assert.ok(html.includes("تقييم حالة طوارئ حادة"));
  for (const key of ["malaria", "paracetamol", "emergency"]) {
    assert.ok(html.includes(`data-preset="${key}"`), `preset ${key}`);
  }
});

// ---------------------------------------------------------------- 2. CORS on every response
await check("OPTIONS preflight is 204 with the mandated CORS headers", async () => {
  const res = await handleRequest(new Request("https://x.dev/", { method: "OPTIONS" }), opts());
  assert.equal(res.status, 204);
  assert.equal(res.headers.get("access-control-allow-origin"), "*");
  assert.equal(res.headers.get("access-control-allow-methods"), "GET, POST, OPTIONS");
});

await check("CORS is present on error responses too", async () => {
  const res = await handleRequest(post("{not json"), opts());
  assert.equal(res.status, 400);
  assert.equal(res.headers.get("access-control-allow-origin"), "*");
  const body = await res.json();
  assert.equal(body.status, "error");
  assert.match(body.response, /JSON/);
});

await check("CORS is present on the health endpoint and /health reports the inference settings", async () => {
  const res = await handleRequest(new Request("https://x.dev/health", { method: "GET" }), opts());
  assert.equal(res.status, 200);
  assert.equal(res.headers.get("access-control-allow-origin"), "*");
  const body = await res.json();
  assert.equal(body.status, "ok");
  assert.equal(body.inference.max_tokens, 2048);
  assert.equal(body.inference.temperature, 0.2);
});

// ---------------------------------------------------------------- 3. POST keeps the app contract
await check("POST returns the exact envelope the Android app parses", async () => {
  const res = await handleRequest(post({ prompt: MALARIA_QUESTION }), opts());
  assert.equal(res.status, 200);
  assert.match(res.headers.get("content-type") || "", /application\/json/);
  const body = await res.json();
  assert.equal(typeof body.response, "string");
  assert.equal(body.status, "success");
  assert.equal(body.model, "llama-3.3-70b-instruct");
  // The app's extractText accepts {response} first; assert the key exists at the top level.
  assert.ok(Object.prototype.hasOwnProperty.call(body, "response"));
});

await check("the answer carries the three mandated sections, in order", async () => {
  const res = await handleRequest(post({ prompt: MALARIA_QUESTION }), opts());
  const { response } = await res.json();
  const one = response.indexOf(SECTIONS.one);
  const two = response.indexOf(SECTIONS.two);
  const three = response.indexOf(SECTIONS.three);
  assert.ok(one >= 0, "section one");
  assert.ok(two > one, "section two after one");
  assert.ok(three > two, "section three after two");
});

await check("severe malaria returns artesunate 2.4 mg/kg at 0/12/24 and never chloroquine as treatment", async () => {
  const res = await handleRequest(post({ prompt: MALARIA_QUESTION }), opts());
  const { response } = await res.json();
  assert.match(response, /2\.4\s*ملغم\/كغم/, "the dose must appear verbatim");
  assert.ok(response.includes("0 و12 و24"), "the 0/12/24 schedule");
  assert.ok(response.includes("أرتيسونات"), "artesunate named");
  // Chloroquine may only appear as the thing NOT to use for severe disease.
  const chloroquineMentions = (response.match(/كلوروكين/g) || []).length;
  if (chloroquineMentions > 0) {
    assert.match(response, / لا\s*\*?\*?يُستخدم|لا يُستخدم|مقاومة/, "any chloroquine mention must be a negative instruction");
  }
});

await check("routine ABG and chest imaging are suppressed, and the trigger is stated", async () => {
  const res = await handleRequest(post({ prompt: MALARIA_QUESTION }), opts());
  const { response } = await res.json();
  assert.match(response, /لا يُطلب غاز الدم الشرياني ولا تصوير الصدر روتينياً/);
  assert.match(response, /SpO2 أقل من 92/);
});

await check("Section 3 carries working WHO and PubMed deep links, built from templates", async () => {
  const res = await handleRequest(post({ prompt: MALARIA_QUESTION }), opts());
  const { response } = await res.json();
  const links = response.match(/https?:\/\/[^\s)]+/g) || [];
  assert.ok(links.length >= 4, `expected at least 4 links, got ${links.length}`);
  assert.ok(links.some((l) => l.startsWith("https://pubmed.ncbi.nlm.nih.gov/?term=")), "pubmed query");
  assert.ok(links.some((l) => l.startsWith("https://www.who.int/publications/i?healthtopics=")), "who publications");
  assert.ok(links.every((l) => l.startsWith("https://")), "https only");
  assert.ok(!links.some((l) => /news-room|fact-sheet/.test(l)), "no newsroom/factsheet links");
  assert.ok(links.some((l) => l.includes("malaria")), "the topic reached the query");
});

await check("the response marks truncation instead of hiding it", async () => {
  const res = await handleRequest(post({ prompt: MALARIA_QUESTION }), opts({ runModel: truncatingModel }));
  const body = await res.json();
  assert.equal(res.status, 200);
  assert.equal(body.truncated, true);
  assert.match(body.response, /اكتمل حدّ التوليد قبل نهاية الإجابة/);
  // Crucially: the sections and references survive a truncated generation, because the server owns them.
  assert.ok(body.response.includes(SECTIONS.three));
  assert.match(body.response, /2\.4\s*ملغم\/كغم/);
});

await check("a complete answer is NOT flagged as truncated", async () => {
  const res = await handleRequest(post({ prompt: MALARIA_QUESTION }), opts());
  const body = await res.json();
  assert.equal(body.truncated, false);
});

// ---------------------------------------------------------------- 4. failure paths are honest
await check("a model error becomes a readable 502, not a stack trace", async () => {
  const res = await handleRequest(post({ prompt: "any" }), opts({ runModel: failingModel }));
  assert.equal(res.status, 502);
  const body = await res.json();
  assert.equal(body.status, "error");
  assert.match(body.response, /تعذّر إكمال الاستدلال/);
  assert.ok(!/at\s+\w+\s+\(/.test(body.response), "no stack frames leaked");
});

await check("a hung model is cut at the configured timeout", async () => {
  const res = await handleRequest(post({ prompt: "any" }), opts({ runModel: slowModel, timeoutMs: 60 }));
  assert.equal(res.status, 504);
  const body = await res.json();
  assert.match(body.response, /انتهت مهلة التوليد/);
});

await check("an empty completion is a 502, never a fabricated answer", async () => {
  const res = await handleRequest(post({ prompt: "any" }), opts({ runModel: async () => ({ response: "   " }) }));
  assert.equal(res.status, 502);
  const body = await res.json();
  assert.equal(body.status, "error");
});

await check("a missing AI binding is a 503 that names the fix", async () => {
  const res = await handleRequest(post({ prompt: "any" }), opts({ runModel: undefined }));
  assert.equal(res.status, 503);
  const body = await res.json();
  assert.match(body.response, /non-empty|غير مربوط|مزوّد/);
  assert.ok(body.hint && body.hint.includes("wrangler.toml"));
});

await check("an empty prompt is rejected before any inference cost", async () => {
  let called = false;
  const spy = async () => { called = true; return { response: "x" }; };
  const res = await handleRequest(post({ prompt: "   " }), opts({ runModel: spy }));
  assert.equal(res.status, 400);
  assert.equal(called, false);
});

await check("GET on an unknown path explains where the UI is", async () => {
  const res = await handleRequest(new Request("https://x.dev/nope", { method: "GET" }), opts());
  assert.equal(res.status, 404);
  const body = await res.json();
  assert.match(body.response, /مسار غير معروف/);
  assert.equal(body.simulator, "/");
});

// ---------------------------------------------------------------- 5. clinical engine, unit level
await check("condition detection handles Arabic orthography variants", async () => {
  assert.equal(detectCondition("الملاريا المنجلية الشديدة").id, "malaria");
  assert.equal(detectCondition("ملاريا").id, "malaria");
  assert.equal(detectCondition("severe falciparum malaria").id, "malaria");
  assert.equal(detectCondition("جرعة الباراسيتامول لطفل").id, "paracetamol");
  assert.equal(detectCondition("septic shock management").id, "sepsis");
});

await check("an unrecognised topic still gets three sections and real links", async () => {
  const res = await handleRequest(post({ prompt: "مريض يعاني من طفح جلدي غامض بعد سفر" }), opts());
  const { response } = await res.json();
  assert.ok(response.includes(SECTIONS.one));
  assert.ok(response.includes("لا يوجد بروتوكول محلي مطابق"));
  assert.match(response, /pubmed\.ncbi\.nlm\.nih\.gov/);
});

await check("the system prompt encodes the clinical mandate", async () => {
  assert.ok(SYSTEM_PROMPT.includes("2.4 ملغم/كغم"));
  assert.ok(SYSTEM_PROMPT.includes("0 و12 و24"));
  assert.ok(/لا تذكر الكلوروكين/.test(SYSTEM_PROMPT));
  assert.ok(/لا تطلب غاز الدم الشرياني ولا صورة الصدر روتينياً/.test(SYSTEM_PROMPT));
  assert.ok(/ممنوع اختلاق PMID/.test(SYSTEM_PROMPT));
  assert.ok(/2024 و2025/.test(SYSTEM_PROMPT));
});

await check("the model is told it owns Section 2 only", async () => {
  assert.match(SYSTEM_PROMPT, /اكتب القسم الثاني فقط/);
});

await check("inference parameters are exactly what the directive requires", async () => {
  assert.equal(INFERENCE.max_tokens, 2048);
  assert.equal(INFERENCE.temperature, 0.2);
});

await check("references are topic-specific and never invented", async () => {
  const refs = referencesFor("severe malaria artesunate");
  assert.equal(refs.length, 4);
  assert.ok(refs.every((r) => /^https:\/\/(pubmed\.ncbi\.nlm\.nih\.gov|www\.who\.int)\//.test(r.url)));
  assert.ok(refs.some((r) => r.url.includes("malaria")));
});

await check("assembled answer keeps every section even with an empty body", async () => {
  const text = assembleAnswer("", "malaria");
  assert.ok(text.includes(SECTIONS.one) && text.includes(SECTIONS.two) && text.includes(SECTIONS.three));
  assert.match(text, /لم يُعِد النموذج نصاً قابلاً للاستخدام/);
});

await check("truncation detector needs both signals, so a terse answer is not flagged", () => {
  assert.equal(looksTruncated("تم.", { usage: { completion_tokens: 3 } }), false);
  assert.equal(looksTruncated("أرتيسونات: يمكن أن يُست", { usage: { completion_tokens: 2048 } }), true);
  assert.equal(looksTruncated("نص طويل جداً".repeat(300), {}), true);
});

await check("model label stays the plain id even if the fast variant is deployed", async () => {
  const res = await handleRequest(
    post({ prompt: MALARIA_QUESTION }),
    opts({ modelId: "@cf/meta/llama-3.3-70b-instruct-fp8-fast" })
  );
  const body = await res.json();
  assert.equal(body.model, MODEL_LABEL);
});

// ---------------------------------------------------------------- 6. the page cannot be injected
await check("HTML in a model body is escaped, not executed", async () => {
  const res = await handleRequest(
    post({ prompt: "test" }),
    opts({ runModel: async () => ({ response: '<img src=x onerror="alert(1)">', usage: { completion_tokens: 5 } }) })
  );
  const { response } = await res.json();
  // The server returns markdown verbatim; the renderer escapes it client-side. Assert the literal is
  // present unchanged (i.e. the server did not "sanitise" by mangling clinical text).
  assert.ok(response.includes("<img src=x"));
  const html = await handleRequest(new Request("https://x.dev/", { method: "GET" }), opts()).then((r) => r.text());
  assert.ok(html.includes("escapeHtml"), "the page escapes before rendering");
});

console.log(`\n${failures.length === 0 ? "GATEWAY VERIFY PASSED" : "GATEWAY VERIFY FAILED"} (${passed} passed, ${failures.length} failed)`);
if (failures.length) {
  failures.forEach((f) => console.error("  - " + f));
  process.exit(1);
}
