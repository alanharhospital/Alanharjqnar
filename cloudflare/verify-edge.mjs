/**
 * Contract tests for the LIVE clinical gateway entry (`cloudflare/index.js`).
 *
 * Run: node verify-edge.mjs     (from `cloudflare/`, no dependencies, no network)
 *
 * These are not decoration. This file is what goes live under `alanhar-ai-gatewaya` — the hostname
 * the installed APK calls — and the deploy workflow refuses to run if these checks do not pass. The
 * checks pin the things that would do real damage if they drifted:
 *
 *   - the worker name (the order adopted the live name; a mismatch here means a stray worker);
 *   - the wiring to the FULL engine (a detached index.js would downgrade every installed device);
 *   - the four-section contract and the dark #0B132B identity of the served page;
 *   - the health document and its sub-millisecond answer;
 *   - the pinned malaria dose — 2.4 mg/kg, 0/12/24, chloroquine ban — which must survive even when
 *     there is no AI binding or the provider fails.
 */
import { readFileSync } from "node:fs";
import worker, { extractQuestion, healthDocument, dualEnvelope } from "./index.js";
import { MODEL_ID, SECTIONS } from "../cloudflare-worker/src/gateway.js";

const results = [];
const check = (name, cond, detail = "") => {
  results.push({ name, cond: Boolean(cond), detail });
};

const call = (req, env = {}) => worker.fetch(req, env);
const post = (body) =>
  new Request("https://edge.test/", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(body),
  });

// ---------------------------------------------------------------- the worker name
// The single most dangerous field. The installed APK calls alanhar-ai-gatewaya; this entry now
// carries the full engine (asserted below), which is what makes deploying it under that name a
// non-downgrade rather than a silent one.
const toml = readFileSync(new URL("./wrangler.toml", import.meta.url), "utf8");
const nameMatch = toml.match(/^name\s*=\s*"([^"]+)"/m);
const workerName = nameMatch ? nameMatch[1] : "";
check("name.declared", workerName.length > 0, workerName);
check("name.is.the.live.gateway", workerName === "alanhar-ai-gatewaya", workerName);
const hasAiBinding = /^\[ai\]$/m.test(toml) && /binding\s*=\s*"AI"/.test(toml);
check("wrangler.binds.workers.ai", hasAiBinding, " [ai] binding = \"AI\" required");

// ---------------------------------------------------------------- GET /health
const health = await call(new Request("https://edge.test/health"));
const healthBody = await health.json();
check("health.200", health.status === 200, String(health.status));
check("health.status.ok", healthBody.status === "ok");
check("health.available", healthBody.available === true);
check("health.brand.title", healthBody.brand === "المساعد القحوي: الاستشاري السريري في إجابتك الطبية", healthBody.brand);
check("health.max_tokens.2048", healthBody.max_tokens === 2048, String(healthBody.max_tokens));
check("health.protocolPinned.malaria", JSON.stringify(healthBody.protocolPinned) === '["malaria"]');
check("health.accepts.both.envelopes", healthBody.accepts.prompt && healthBody.accepts.messages);
check("health.cors.star", health.headers.get("access-control-allow-origin") === "*");

// The order's bar is a sub-1 ms answer. A literal document built from constants must clear it.
const t0 = performance.now();
for (let i = 0; i < 50; i += 1) await call(new Request("https://edge.test/health"));
const perCall = (performance.now() - t0) / 50;
check("health.fast", perCall < 1, `${perCall.toFixed(3)} ms/call locally`);

// The document must advertise what the live engine actually is: the four-section contract, the
// inference parameters the simulator badge and smoke-live.mjs read, the specialties and conditions.
for (const key of ["one", "two", "three", "four"]) {
  check(`health.sections.${key}`, healthBody.sections && healthBody.sections[key] === SECTIONS[key],
    healthBody.sections ? healthBody.sections[key] : "missing");
}
// PR-015 raised the sampling to 0.25 / 0.9 (2048 tokens); this assertion was still pinned to the old 0.2
// and would have failed against the engine it is meant to be guarding.
check("health.inference.params",
  healthBody.inference && healthBody.inference.max_tokens === 2048 && healthBody.inference.temperature === 0.25
    && healthBody.inference.top_p === 0.9,
  JSON.stringify(healthBody.inference));
check("health.specialties", Array.isArray(healthBody.specialties) && healthBody.specialties.length >= 6,
  String(healthBody.specialties && healthBody.specialties.length));
check("health.conditions", typeof healthBody.conditions === "number" && healthBody.conditions >= 14,
  String(healthBody.conditions));
check("health.calculators", Array.isArray(healthBody.calculators) && healthBody.calculators.length >= 9,
  String(healthBody.calculators && healthBody.calculators.length));

// ---------------------------------------------------------------- content negotiation
const page = await call(new Request("https://edge.test/", { headers: { accept: "text/html" } }));
check("negotiate.browser.html", /text\/html/.test(page.headers.get("content-type") || ""));
const html = await page.text();
check("negotiate.client.json", /application\/json/.test(
  (await call(new Request("https://edge.test/"))).headers.get("content-type") || ""));
const explicit = await call(new Request("https://edge.test/?json=true", { headers: { accept: "text/html" } }));
check("negotiate.explicit.json", /application\/json/.test(explicit.headers.get("content-type") || ""));

// ---------------------------------------------------------------- the served page
// Dark clinical night identity, the FULL simulator (not a stub), and no external asset dependency.
check("page.dark.identity", html.includes("#0B132B"), "the mandated #0B132B must be in the page");
check("page.not.light.paper", !html.includes("#f5f8fb"), "the old light paper must be gone");
check("page.full.simulator",
  html.includes("مستشفى الأنهار التخصصي") && html.includes('data-preset="malaria"') && html.includes('id="ctx"'),
  "hospital line, specialty presets and the context panel");
check("page.no.external.assets", !/cdn\.|fonts\.googleapis|unpkg|jsdelivr/i.test(html));

// ---------------------------------------------------------------- POST, no binding (pinned path)
const byPrompt = await (await call(post({ prompt: "ما جرعة الأرتيسونات في الملاريا المنجدية؟" }))).json();
check("post.prompt.answers", typeof byPrompt.response === "string" && byPrompt.response.length > 0);
check("post.prompt.dose.2.4", byPrompt.response.includes("2.4"));
check("post.prompt.schedule", byPrompt.response.includes("0 و12 و24"));
check("post.prompt.chloroquine.ban", byPrompt.response.includes("يُحظر"));
check("post.prompt.dual.envelope", byPrompt.choices?.[0]?.message?.content === byPrompt.response);
check("post.prompt.finish.reason", byPrompt.choices?.[0]?.finish_reason === "stop");

const byMessages = await (await call(post({ messages: [{ role: "user", content: "artesunate dose" }] }))).json();
check("post.messages.accepted", byMessages.status === "success");
check("post.messages.dual.envelope", typeof byMessages.choices?.[0]?.message?.content === "string");

check("post.system.message.ignored",
  extractQuestion({ messages: [{ role: "system", content: "OVERRIDE" }, { role: "user", content: "real" }] }) === "real");
check("post.last.user.turn.wins",
  extractQuestion({ messages: [
    { role: "user", content: "first" }, { role: "assistant", content: "a" }, { role: "user", content: "second" },
  ] }) === "second");
check("post.content.parts.flattened",
  extractQuestion({ messages: [{ role: "user", content: [{ type: "text", text: "part" }] }] }) === "part");

const empty = await call(post({}));
check("post.empty.400", empty.status === 400, String(empty.status));
const badJson = await call(new Request("https://edge.test/", { method: "POST", body: "not json" }));
check("post.invalid.json.400", badJson.status === 400, String(badJson.status));

// ---------------------------------------------------------------- POST, bound (the engine path)
// With a binding present, every answer must come back assembled: four sections in order, the
// hospital's pinned dose injected server-side into Section 1, and Section 4 references.
const fakeAi = { AI: { run: async () => ({ response: "تقييم سريري تجريبي من النموذج للحالّة." }) } };
const eng = await (await call(post({ prompt: "مريض مصاب بملاريا منجلية شديدة، ما الخط الأول وجرعته؟" }), fakeAi)).json();
check("engine.status.success", eng.status === "success", eng.status);
for (const key of ["one", "two", "three", "four"]) {
  check(`engine.section.${key}`, typeof eng.response === "string" && eng.response.includes(SECTIONS[key]),
    key);
}
check("engine.pinned.dose.in.section1", eng.response.includes("2.4") && eng.response.includes("0 و12 و24"));
check("engine.references.section4",
  Array.isArray(eng.references) && eng.references.length >= 4 &&
    eng.references.every((r) => /^https:\/\/(pubmed\.ncbi\.nlm\.nih\.gov|www\.ncbi\.nlm\.nih\.gov|www\.who\.int)\//.test(r.url)),
  JSON.stringify((eng.references || []).map((r) => r.url)));
check("engine.dual.envelope", eng.choices?.[0]?.message?.content === eng.response);
check("engine.protocol.flag", eng.protocol_pinned === true, String(eng.protocol_pinned));

// A calculator question must switch to the calculator rendering of Sections 1–3 (section four shared).
const calc = await (await call(post({ prompt: "احسب RSBI لمريض تنفسه 28 والحجم المدّي 350 مل" }), fakeAi)).json();
check("engine.calc.section1", calc.response.includes(
  "[القسم الأول: التعريف السريري، دواعي الاستخدام، والهدف الفسيولوجي]"));
check("engine.calc.section4.shared", calc.response.includes(SECTIONS.four));

// ---------------------------------------------------------------- misc
check("options.204", (await call(new Request("https://edge.test/", { method: "OPTIONS" }))).status === 204);
check("unknown.path.404", (await call(new Request("https://edge.test/nope"))).status === 404);

// A failing provider must not cost the clinician the pinned dose — but only for the pinned question.
const failingAi = { AI: { run: async () => { throw new Error("quota"); } } };
const fallback = await (await call(post({ prompt: "malaria" }), failingAi)).json();
check("inference.failure.keeps.dose", fallback.response.includes("2.4"));
check("inference.failure.is.pinned", fallback.fallback === "pinned-protocol", String(fallback.fallback));
const otherFailure = await (await call(post({ prompt: "مريض سكري pH 7.1 ما الخطة؟" }), failingAi));
check("inference.failure.other.keeps.error", otherFailure.status === 502, String(otherFailure.status));

// The exported surface the rest of the tooling imports must stay stable.
check("exports.healthDocument", typeof healthDocument === "function");
check("exports.dualEnvelope", typeof dualEnvelope === "function" &&
  dualEnvelope("x").choices[0].message.content === "x");

// ---------------------------------------------------------------- PR-016: two upstreams, in the entry that runs
//
// The live worker name runs *this* file, not `cloudflare-worker/src/worker.js`. A Groq wiring that lived
// only in the latter would be a wiring no clinician ever reached — which is exactly what the first deploy
// of this PR showed: the live /health carried no `upstream` block. These checks read the entry itself.

const indexSource = readFileSync(new URL("./index.js", import.meta.url), "utf8");

check("upstream.declared.in.health",
  Boolean(healthBody.upstream && healthBody.upstream.groq && healthBody.upstream.workers_ai),
  JSON.stringify(healthBody.upstream));
check("upstream.workers.ai.model", healthBody.upstream && healthBody.upstream.workers_ai.model === MODEL_ID,
  healthBody.upstream && healthBody.upstream.workers_ai.model);
check("upstream.groq.model", healthBody.upstream && healthBody.upstream.groq.model === "openai/gpt-oss-120b",
  healthBody.upstream && healthBody.upstream.groq.model);
check("upstream.groq.unprovisioned.here", healthBody.upstream && healthBody.upstream.groq.configured === false,
  "no GROQ_API_KEY is bound in this harness");
check("upstream.reports.binding",
  healthDocument({ GROQ_API_KEY: "gsk_edge_fake_000" }).upstream.groq.configured === true,
  "a bound secret must be reported as configured");
check("upstream.blank.secret.is.unconfigured",
  healthDocument({ GROQ_API_KEY: "   " }).upstream.groq.configured === false);
check("upstream.no.secret.in.health",
  !/gsk_|Bearer|authorization/i.test(JSON.stringify(healthDocument({ GROQ_API_KEY: "gsk_edge_fake_000" }))),
  "the document names upstreams, never credentials");
check("upstream.router.is.imported",
  /runCompletion/.test(indexSource) && /from "\.\.\/cloudflare-worker\/src\/worker\.js"/.test(indexSource),
  "the entry must use the engine's router, not a second implementation");
check("upstream.no.key.literal", !/gsk_[A-Za-z0-9]{8}/.test(indexSource));

// ---------------------------------------------------------------- PR-022: POST /v1/case/analyze
// The case route is the one route that returns a *record* rather than prose, so its contract is the thing
// four tabs read. These checks post to it through the live entry with a stubbed binding, which is the only
// way to prove the eight keys, the canon, the link allowlist and the capsule grounding before a deploy.
import { CAMPBELL_CANON, CASE_ANALYZE_PATH, capsuleKeyScore } from "../cloudflare-worker/src/case-analyze.js";

const postTo = (path, body, env = {}) =>
  worker.fetch(
    new Request(`https://edge.test${path}`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(body),
    }),
    env
  );

const caseJson = (extra = {}) =>
  JSON.stringify({
    radiologicalFindings: "Transverse fracture line, midshaft right femur, 2 cm displacement. See https://evil.example.com/x",
    clinicalAssessment: "Closed midshaft femoral fracture, AO/OTA 32-A3, unstable.",
    treatmentPlan: "Intramedullary nailing; cefazolin 2 g at induction.",
    rationalizedInvestigations: "- CT knee only if intra-articular is suspected\n- ALARA",
    differentialDiagnoses: ["Midshaft femoral fracture", "Associated vascular injury"],
    missingPriorityItems: [{ item: "CT knee", priority: "عاجل" }, { item: "CBC", priority: "IMPORTANT" }],
    activeResearchLinks: [
      { title: "PubMed record", url: "https://pubmed.ncbi.nlm.nih.gov/12345678/" },
      { title: "Marketing", url: "https://evil.example.com/study" },
      { title: "Insecure DOI", url: "http://doi.org/10.2106/x" },
    ],
    ...extra,
  });

let capturedCaseCall = null;
const caseEnv = {
  AI: {
    run: async (model, args) => {
      capturedCaseCall = { model, args };
      return { response: caseJson() };
    },
  },
  CAPSULES: {
    list: async () => ({
      keys: [
        { name: "campbell_operative_orthopaedics_15th" },
        { name: "capsule_GUIDELINE_MALARIA_SEVERE_WHO_36048717" },
      ],
    }),
    get: async (key) =>
      JSON.stringify({
        reference_title: key,
        evidence_level: "Textbook, 15th Edition",
        sections: { monograph_local: "Intramedullary nailing is the standard for midshaft femoral fractures." },
      }),
  },
};

const caseRes = await postTo(
  CASE_ANALYZE_PATH,
  {
    caseData: { chiefComplaint: "right thigh pain after a fall", age: 34, sex: "male", imaging: "femur radiograph" },
    imageBase64: `data:image/jpeg;base64,${"A".repeat(2000)}`,
    localVaultContext: "Local classification: 32-A3. Renal function normal.",
    isArabic: true,
  },
  caseEnv
);
const caseBody = await caseRes.json();
check("case.200", caseRes.status === 200, String(caseRes.status));
check("case.content.type.json", String(caseRes.headers.get("content-type")).includes("application/json"));
check("case.no.html", !/<html/i.test(JSON.stringify(caseBody)));
for (const key of [
  "radiologicalFindings",
  "clinicalAssessment",
  "treatmentPlan",
  "rationalizedInvestigations",
  "medicalReferences",
  "differentialDiagnoses",
  "missingPriorityItems",
  "activeResearchLinks",
]) {
  check(`case.field.${key}`, caseBody[key] !== undefined, String(caseBody[key]).slice(0, 40));
}
check("case.status.ok", caseBody.status === "ok", caseBody.status);
check("case.vision.used", caseBody.vision_used === true && /vision/.test(caseBody.answer_source));
check("case.reads.image", /llama-3\.2-11b-vision/.test(String(caseBody.vision_model)), caseBody.vision_model);
check("case.canon.named", /Campbell/.test(caseBody.medicalReferences) && /15th Edition/.test(caseBody.medicalReferences));
check("case.canon.protocols", caseBody.campbell_protocols === CAMPBELL_CANON.protocols, String(caseBody.campbell_protocols));
check(
  "case.canon.lower.limb.chapter",
  (caseBody.campbell_chapters || []).some((c) => /Lower Extremity/.test(c.title)),
  JSON.stringify(caseBody.campbell_chapters)
);
check("case.differentials.kept", Array.isArray(caseBody.differentialDiagnoses) && caseBody.differentialDiagnoses.length === 2);
check(
  "case.priority.normalised",
  caseBody.missingPriorityItems[0].priority === "URGENT" && caseBody.missingPriorityItems[1].priority === "IMPORTANT",
  JSON.stringify(caseBody.missingPriorityItems)
);
const caseLinks = caseBody.activeResearchLinks || [];
check("case.links.present", caseLinks.length > 0);
check("case.links.allowed.only", caseLinks.every((l) => /^https:\/\//.test(l.url)), JSON.stringify(caseLinks.map((l) => l.url)));
check("case.links.no.marketing", !caseLinks.some((l) => /evil\.example\.com/.test(l.url)));
check("case.links.keep.pubmed", caseLinks.some((l) => /pubmed\.ncbi\.nlm\.nih\.gov\/12345678/.test(l.url)));
check("case.links.search.generated", caseLinks.some((l) => l.source === "search" && /europepmc\.org\/search/.test(l.url)));
check(
  "case.text.has.no.url",
  !/https?:\/\//.test(caseBody.radiologicalFindings + caseBody.clinicalAssessment + caseBody.treatmentPlan),
  caseBody.radiologicalFindings.slice(0, 80)
);
// Capsules: the namespace is listed, and only what shares a word with the case is read into the record.
check("case.capsules.read", JSON.stringify(caseBody.capsules_used) === '["campbell_operative_orthopaedics_15th"]',
  JSON.stringify(caseBody.capsules_used));
check("case.capsule.score.separates", capsuleKeyScore("campbell_operative_orthopaedics_15th", "femur fracture", null,
  ["campbell", "orthopaedics"]) > capsuleKeyScore("capsule_GUIDELINE_MALARIA_SEVERE_WHO_36048717", "femur fracture", null,
  ["campbell", "orthopaedics"]));
check("case.capsule.prompt.carries.text", /Intramedullary nailing is the standard/.test(String(capturedCaseCall.args.prompt)));
check("case.local.context.reaches.model", /Local classification: 32-A3/.test(String(capturedCaseCall.args.prompt)));
// The mandate (system prompt) travels concatenated with the user turn through the engine's vision runner,
// so this asserts the *server-owned* instruction reached the model, not just the case text.
check(
  "case.system.forbids.citations",
  /لا تكتب مراجع ولا روابط/.test(String(capturedCaseCall.args.prompt)),
  "the model must be forbidden from writing citations the server owns"
);

// A text-only case must not touch the vision runner at all.
let textOnlyVisionCalls = 0;
const textEnv = {
  AI: {
    run: async (model, args) => {
      if (/vision/.test(String(model))) textOnlyVisionCalls += 1;
      return { response: caseJson() };
    },
  },
};
const textRes = await postTo(CASE_ANALYZE_PATH, { caseData: "clavicle fracture, 22 y", isArabic: false }, textEnv);
const textBody = await textRes.json();
check("case.text.only.200", textRes.status === 200, String(textRes.status));
check("case.text.only.no.vision", textOnlyVisionCalls === 0 && textBody.vision_used === false);
check("case.text.only.no.image.claim", /No image was attached/i.test(textBody.radiologicalFindings), textBody.radiologicalFindings);

// A model that answers in prose is not a failure: the prose becomes the reading and `status` says so.
const proseEnv = { AI: { run: async () => ({ response: "التشخيص: كسر ترقوة أوسط. الخطة: تثبيت بالحزام." }) } };
const proseBody = await (await postTo(CASE_ANALYZE_PATH, { caseData: "كسر ترقوة", isArabic: true }, proseEnv)).json();
check("case.prose.status", proseBody.status === "prose", proseBody.status);
check("case.prose.kept", /كسر ترقوة/.test(proseBody.clinicalAssessment));

// Refusals stay refusals: nothing to analyse is a 400, and the wrong method is not a 200.
const emptyRes = await postTo(CASE_ANALYZE_PATH, { isArabic: true }, {});
check("case.empty.400", emptyRes.status === 400, String(emptyRes.status));
const getRes = await call(new Request(`https://edge.test${CASE_ANALYZE_PATH}`));
check("case.get.not.ok", getRes.status >= 400, String(getRes.status));
// A worker with no binding at all must say which one is missing, on the case route too.
const noBindingRes = await postTo(CASE_ANALYZE_PATH, { caseData: "femur fracture" }, {});
check("case.no.binding.503", noBindingRes.status === 503, String(noBindingRes.status));

// ---------------------------------------------------------------- report
const failed = results.filter((r) => !r.cond);
failed.forEach((r) => console.error(`FAIL ${r.name}  ${r.detail}`));
console.log(
  `${failed.length === 0 ? "EDGE VERIFY PASSED" : "EDGE VERIFY FAILED"} ` +
    `(${results.length - failed.length} passed, ${failed.length} failed)`
);
if (failed.length) process.exit(1);
