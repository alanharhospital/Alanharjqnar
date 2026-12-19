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

/**
 * Workers AI's daily free neuron allocation (error 4006) is an *account* ceiling, not a gateway defect.
 *
 * Reporting it as a deployment failure teaches the next reader to ignore red runs — the opposite of what
 * a smoke test is for. A quota refusal is recorded loudly and skipped; every other failure stays one.
 */
const quotaHits = [];
function isQuota(body) {
  const text = String(body || "");
  return text.includes("4006") || text.includes("daily free allocation");
}
/**
 * PR-016 — a metered provider, not a broken gateway.
 *
 * Groq's free tier meters tokens per minute (TPM 8000 on gpt-oss-120b, measured live on 2026-12-13), and
 * this suite asks four clinical questions back to back — which is more than a free minute holds. A 429,
 * or the pinned rescue that carries `upstream_error` naming one, is reported as a skip with the limit
 * quoted, because failing here would blame the code for the plan the account is on.
 */
function isRateLimit(body) {
  const text = typeof body === "string" ? body : JSON.stringify(body || {});
  return (
    (body && body.rate_limited === true) ||
    /"rate_limited"\s*:\s*true|429|rate limit|TPM\)?: Limit/i.test(text)
  );
}
function skipRateLimit(step, detail) {
  quotaHits.push(step);
  const limit = (String(detail || "").match(/on tokens per [a-z]+ \(TPM\): Limit \d+/i) || [])[0];
  console.log(`SKIP ${step} — the free-metered upstream is out for this minute${limit ? ` (${limit})` : ""}`);
  console.log(`::warning title=RATE-LIMIT::${step} — Groq meters per minute; not counted as a gateway failure.`);
}
function skipQuota(step) {
  quotaHits.push(step);
  console.log(`SKIP ${step} — Workers AI free daily allocation exhausted (4006)`);
  console.log(`::warning title=QUOTA::${step} — free daily neurons exhausted; not counted as a gateway failure.`);
}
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
    // PR-015 — 2048 tokens, 0.25, top_p 0.9. Pinned here as well as in the offline suite, because the
    // deployed worker is the only place a *silent* config regression would reach a clinician.
    const inf = body.inference || {};
    if (inf.max_tokens !== 2048 || inf.temperature !== 0.25 || inf.top_p !== 0.9) {
      bad(`inference parameters drifted: ${JSON.stringify(inf)}`);
    } else {
      ok("inference parameters are 2048 / 0.25 / 0.9");
    }
    if (!/^@cf\/meta\/llama-3\.3-70b-instruct-fp8-fast$/.test(body.modelId || "")) {
      bad(`primary model is ${body.modelId}, expected the 70B fp8`);
    } else {
      ok(`primary model is ${body.modelId}`);
    }
    const chain = body.modelFallbacks || [];
    if (chain.length < 1 || chain[0] !== "@cf/meta/llama-3.1-70b-instruct") {
      bad(`model fallback chain is ${JSON.stringify(chain)}`);
    } else {
      ok(`fallback chain: ${chain.join(" → ")}`);
    }
    // PR-016 — which upstreams this deployment can actually reach. "Configured: false" is reported as a
    // warning, not a failure: an unprovisioned secret still leaves a working worker on Workers AI.
    const up = body.upstream;
    if (!up || !up.groq || !up.workers_ai) {
      bad("/health does not publish the upstream block (PR-016)");
    } else if (up.groq.configured === true) {
      ok(`upstreams: groq ${up.groq.model} → workers_ai ${up.workers_ai.model}`);
    } else {
      console.log(`     NOTE groq is not configured on this deployment; every answer comes from ${up.workers_ai.model}`);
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

// ---------------------------------------------------------------- POST with OpenAI messages
// The Android client speaks chat-completions. If this shape is rejected the app reports a dead gateway.
try {
  const res = await fetch(`${base}/`, {
    method: "POST",
    headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
    body: JSON.stringify({ messages: [{ role: "user", content: "ما جرعة الباراسيتامول لطفل 12 كغم؟" }] }),
  });
  // Read the body once: a response is a stream, and cloning after `json()` is an error, not a retry.
  const raw = await res.text();
  let d = null;
  try { d = JSON.parse(raw); } catch { /* reported below */ }
  const text = d && d.choices && d.choices[0] && d.choices[0].message && d.choices[0].message.content;
  if (res.status !== 200 && isQuota(raw)) skipQuota("POST messages");
  else if (isRateLimit(d || raw)) skipRateLimit("POST messages", d && (d.upstream_error || d.response));
  else if (res.status !== 200) bad(`POST messages returned HTTP ${res.status}`);
  else if (!text || !text.length) bad("POST messages returned no choices[0].message.content");
  else if (text !== d.response) bad("POST messages: choices[0] and .response disagree");
  else ok(`POST messages 200 — ${text.length} chars, dual envelope consistent`);
} catch (err) {
  bad(`POST messages failed: ${err.message}`);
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

  if (res.status !== 200 && isQuota(raw)) {
    skipQuota("POST / (consultation)");
  } else if (isRateLimit(body || raw)) {
    skipRateLimit("POST / (consultation)", body && (body.upstream_error || body.response));
  } else if (res.status !== 200 || !body) {
    bad(`POST / returned HTTP ${res.status}: ${raw.slice(0, 200)}`);
  } else if (body.status !== "success" || typeof body.response !== "string") {
    bad(`POST / envelope is wrong: ${raw.slice(0, 200)}`);
  } else {
    ok(
      `POST / 200 in ${ms} ms — ${body.response.length} chars, model ${body.model}, ` +
        `upstream ${body.provider ? `${body.provider}/${body.upstream_model}` : "unattributed"}, truncated=${body.truncated}`
    );
    // PR-016 — the answer must name its upstream when the worker ran through the two-upstream router.
    if (body.provider && !["groq", "workers_ai"].includes(body.provider)) {
      bad(`unknown upstream reported: ${body.provider}`);
    } else if (body.provider === "groq" && !/^openai\/gpt-oss-(120|20)b$/.test(body.upstream_model || "")) {
      // Groq retired the Llama 70B on 2026-08-16; only the gpt-oss pair is served to a free key.
      bad(`groq answered with ${body.upstream_model}, expected openai/gpt-oss-120b`);
    } else if (body.provider) {
      ok(`answered by ${body.provider} (${body.upstream_model})`);
    }
    console.log(`     latency_ms (worker-reported): ${body.latency_ms}`);

    const missing = SECTIONS.filter((h) => !body.response.includes(h));
    if (missing.length) {
      // The pinned-protocol rescue answers with the dose and no sections. When that happens the reason the
      // provider failed is the only useful thing on the wire, so it is printed, not inferred.
      const why = body.upstream_error ? ` — upstream said: ${String(body.upstream_error).slice(0, 300)}` : "";
      bad(`missing sections: ${missing.join(" | ")}${why}`);
    }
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

// --------------------------------------------- PR-013: the vision capability, as deployed
// Whether the *worker* can read a photograph is a deployment fact, and /health is where it is published.
// A 200 on /health with `vision.available: true` is what makes the vision path a promise instead of a
// code path that only exists in the repository.
try {
  const doc = await fetch(`${base}/health`).then((r) => r.json());
  const vision = doc && doc.vision;
  if (!vision || typeof vision !== "object") bad("/health does not publish a vision block");
  else if (vision.available !== true) bad(`vision.available is ${JSON.stringify(vision.available)} — the AI binding may be missing`);
  else if (!vision.model) bad("vision.model is missing");
  else ok(`vision available — model ${vision.model}, max ${Math.round(vision.maxBytesPerImage / 1024)} KB, mimes ${vision.mimeTypes.length}`);
  if (vision && (vision.maxImages !== 1 || vision.maxBytesPerImage !== 5_000_000)) {
    bad(`vision limits drifted: ${vision.maxImages} image(s), ${vision.maxBytesPerImage} bytes`);
  } else if (vision) ok("vision limits are 1 image / 5 MB");
} catch (err) {
  bad(`vision probe failed: ${err.message}`);
}

// ------------------------------------------------- PR-011: /v1/app-version, live
// This is the document the installed app reads on every launch. A worker that answers it only in
// miniflare is a worker the doctor's phone cannot update from.
const updFailuresBefore = failures;
try {
  const { value: res, ms } = await timed(() => fetch(`${base}/v1/app-version`, { headers: { Accept: "application/json" } }));
  const body = await res.json().catch(() => null);
  if (res.status !== 200 || !body) {
    bad(`/v1/app-version returned HTTP ${res.status}`);
  } else {
    ok(`/v1/app-version 200 in ${ms} ms — code ${body.latest_version_code}, name ${body.latest_version_name}`);
    if (!Number.isInteger(body.latest_version_code) || body.latest_version_code < 1) {
      bad(`latest_version_code is not a positive integer: ${JSON.stringify(body.latest_version_code)}`);
    } else ok("latest_version_code is a positive integer");
    if (typeof body.release_notes !== "string" || !body.release_notes.trim()) bad("release_notes is empty");
    else ok("release_notes is present");
    if (typeof body.is_critical !== "boolean") bad("is_critical is not a boolean");
    else ok(`is_critical is a boolean (${body.is_critical})`);
    if (typeof body.apk_download_url !== "string" || !body.apk_download_url.startsWith("https://")) {
      bad(`apk_download_url is not https: ${JSON.stringify(body.apk_download_url)}`);
    } else if (!body.apk_download_url.endsWith(".apk")) {
      bad(`apk_download_url does not name an APK: ${body.apk_download_url}`);
    } else ok(`apk_download_url is https and names an APK (${body.apk_download_url.split("/").pop()})`);
    if (res.headers.get("access-control-allow-origin") !== "*") bad("/v1/app-version is missing CORS *");
    else ok("/v1/app-version carries Access-Control-Allow-Origin: *");
  }
  const post = await fetch(`${base}/v1/app-version`, { method: "POST", body: "{}" });
  if (post.status !== 405) bad(`POST /v1/app-version returned ${post.status}, expected 405`);
  else ok("POST /v1/app-version is refused with 405");
  // The run log is not always readable from a review, so the verified contract is also emitted as a
  // notice: the annotation list is the one place that survives long enough to be audited.
  if (failures === updFailuresBefore) {
    console.log(
      `::notice title=UPDATE::/v1/app-version live — HTTP 200, code ${body.latest_version_code} ` +
        `(${body.latest_version_name}), notes ${body.release_notes.length} chars, url ${body.apk_download_url}, POST 405`
    );
  }
} catch (err) {
  bad(`/v1/app-version failed: ${err.message}`);
}

if (quotaHits.length) {
  console.log(
    `\nQUOTA: ${quotaHits.length} probe(s) skipped — Workers AI free daily allocation is exhausted on this account. ` +
      `The code is not implicated; a paid plan or the next UTC day restores inference.`
  );
}
console.log(failures === 0 ? "LIVE GATEWAY PASSED (quota-permitting)" : `LIVE GATEWAY FAILED (${failures})`);
process.exit(failures === 0 ? 0 : 1);
