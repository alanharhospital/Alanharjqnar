/**
 * Al-Anhar Clinical Gateway — the LIVE worker entry point (worker `alanhar-ai-gatewaya`).
 *
 * ## What this file is, and what changed
 *
 * This is the script behind `https://alanhar-ai-gatewaya.ammaralqhwi20.workers.dev` — the hostname
 * compiled into the installed APK. It used to be a minimal, dependency-free edge; by the final-sprint
 * order it was upgraded *before* being allowed to carry the live name, so the deploy cannot downgrade
 * anything. The upgrade is structural, not cosmetic:
 *
 *   1. **The full clinical engine is imported, not reimplemented.** `../cloudflare-worker/src/gateway.js`
 *      (nine calculators, ventilation, Williams obstetrics, Fouda pharmacology, the four-section
 *      assembly, 66+ assertions) and `../cloudflare-worker/src/simulator.js` (the interactive page) are
 *      the single source of truth. Wrangler bundles them; nothing is copied, so the two trees cannot
 *      drift apart — a dose edited in the engine is the dose that goes live.
 *   2. **`GET /health` stays a static literal** — no binding, no await, no `Date.now()` — which is what
 *      makes it answer in well under a millisecond while still advertising the four-section contract.
 *   3. **The simulator is served with the dark clinical night identity `#0B132B`** (restyled at its
 *      source in `simulator.js`, not forked here).
 *   4. **The pinned severe-malaria response survives.** When Workers AI is not bound (local runs) or the
 *      provider fails on a protocol-pinned question, the hospital's Artesunate 2.4 mg/kg protocol is
 *      returned verbatim — an inference failure must not cost the clinician the dose. A failed provider
 *      on any *other* question keeps the honest error; it does not get a malaria answer it never asked.
 *
 * ## Contracts
 *
 *   GET  /health                      → 200 JSON, static literal, no I/O (< 1 ms)
 *   GET  /  (Accept: text/html)       → the dark simulator
 *   GET  /  (?json=true | no Accept)  → the engine's status document
 *   POST / | /api | /ask              → 200 JSON, dual envelope, four sections (model-bound) or the
 *                                       pinned malaria protocol (no binding / provider failure)
 *   OPTIONS /                         → 204 CORS
 *
 * Relative paths only. Nothing here reads a secret, stores a patient datum, or logs a prompt.
 */

import { SIMULATOR_HTML } from "../cloudflare-worker/src/simulator.js";
import {
  BRAND,
  CALCULATORS,
  CONDITIONS,
  INFERENCE,
  MODEL_FALLBACKS,
  MODEL_ID,
  MODEL_LABEL,
  SECTIONS,
  SECTIONS_CALC,
  SPECIALTIES,
  detectCondition,
  dualEnvelope,
  extractQuestion,
  healthDocument as engineHealthDocument,
  wantsJsonResponse,
} from "../cloudflare-worker/src/gateway.js";
// PR-016 — the same two-upstream router the engine's own worker uses. Imported, not copied: this
// entry is what the live worker name actually runs, so a Groq wiring that existed only in
// `cloudflare-worker/src/worker.js` would be a wiring that never reached a clinician.
import engineWorker, { groqConfigured, groqModels } from "../cloudflare-worker/src/worker.js";

// The public surface the contract tests import. One engine, one envelope, one question extractor.
export { dualEnvelope, extractQuestion, wantsJsonResponse as wantsJson };

/**
 * The one protocol-pinned dose this gateway guarantees without a model.
 *
 * Kept as a literal (rather than assembled) so it cannot be paraphrased, reordered or truncated by
 * anything — including a future refactor of the engine. Its wording is asserted in `verify-edge.mjs`.
 */
const MALARIA_PROTOCOL_AR = [
  "**بروتوكول الملاريا المنجلية الشديدة — الأنهار**",
  "",
  "**الجرعة:** أرتيسونات وريدياً **2.4 ملغم/كغم** بالوزن الفعلي عند الساعة **0 و12 و24**، ثم مرة واحدة "
    + "يومياً حتى يُحتمل العلاج الفموي.",
  "",
  "**يُحظر:** الكلوروكين في المرض الشديد.",
  "",
  "**الفحوصات:** لا يُطلب غاز الدم الشرياني ولا تصوير الصدر إلا بضائقة تنفسية صريحة أو SpO2 أقل من 92%.",
].join("\n");

/** Superset of the engine's CORS: `Authorization` is allowed for hospital-network clients. */
const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, POST, OPTIONS",
  "access-control-allow-headers": "Content-Type, Accept, Authorization",
  "access-control-max-age": "86400",
};

const json = (payload, status = 200) =>
  new Response(JSON.stringify(payload), {
    status,
    headers: { ...CORS, "content-type": "application/json; charset=utf-8" },
  });

/**
 * The health document. A literal built from engine constants: this path does no work, which is what
 * makes it answer in under a millisecond. It carries both contracts — the edge's top-level
 * `max_tokens`, and the gateway's `inference` / `sections` / `specialties` that the simulator badge,
 * the Android probe and `smoke-live.mjs` read.
 */
export function healthDocument(env = {}) {
  const modelId = (env && env.MODEL_ID) || MODEL_ID;
  const fallbacks = env && typeof env.MODEL_FALLBACKS === "string"
    ? env.MODEL_FALLBACKS.split(",").map((m) => m.trim()).filter(Boolean)
    : MODEL_FALLBACKS;
  // The engine's document is a pure function of constants, so merging it keeps the sub-millisecond
  // guarantee while removing a second, thinner truth: the first live deploy published an /health with no
  // `modelFallbacks` and no `vision` block, and `smoke-live.mjs` — correctly — refused to call that healthy.
  const engine = engineHealthDocument({
    modelId,
    modelFallbacks: fallbacks,
    groqConfigured: groqConfigured(env),
    groqModel: groqModels(env)[0],
    // The engine reports `vision.available` from whether it was given a vision runner; this entry hands
    // the engine's own worker the request, so the honest predicate here is "is the AI binding attached" —
    // the same binding the engine builds `runVision` from.
    runVision: env && env.AI ? () => {} : undefined,
    // PR-019 — the same two facts the engine reports, so the live /health says whether the capsule vault
    // is attached. The namespace id is not a secret (it is public in wrangler.toml); the token is, and is
    // never read here.
    capsulesBound: Boolean(env && env.CAPSULES),
    capsulesNamespace: (env && env.CAPSULES_NAMESPACE) || null,
  });
  return {
    ...engine,
    status: "ok",
    // Static by design: every deployment of this worker declares `[ai] binding = "AI"` in wrangler.toml,
    // so the binding is a property of the artifact, not of the request. The document must not do I/O
    // to discover what the deployment already knows — that is the sub-millisecond guarantee.
    available: true,
    brand: BRAND.title,
    model: MODEL_LABEL,
    modelId: MODEL_ID,
    max_tokens: INFERENCE.max_tokens,
    inference: INFERENCE,
    accepts: { prompt: true, messages: true },
    sections: SECTIONS,
    sectionsCalc: SECTIONS_CALC,
    specialties: SPECIALTIES,
    conditions: CONDITIONS.length,
    calculators: CALCULATORS.map((c) => c.id),
    protocolPinned: CONDITIONS.filter((c) => c.protocol).map((c) => c.id),
  };
}

/** True when the question is about the hospital's one protocol-pinned condition (severe malaria). */
function pinnedCondition(question) {
  const condition = detectCondition(question);
  if (condition && condition.protocol) return condition;
  // The engine's matcher is keyword-based; keep the edge's looser regex as the last resort so a
  // phrasing like "المنجدية" can never fall through to a bare provider error.
  if (/ملاريا|malaria/i.test(question)) return { id: "malaria" };
  return null;
}

export default {
  async fetch(request, env, ctx) {
    const method = (request.method || "GET").toUpperCase();
    if (method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });

    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";

    // The one path this file owns: a literal document, merged from the engine's, that answers in
    // microseconds and never touches a binding. Everything else is the engine's own worker.
    if (method === "GET" && path === "/health") return json(healthDocument(env));

    // PR-016 — one implementation, not two. This entry used to build its own single-model `runModel`,
    // which meant no Groq, no model fallback chain and no vision path on the hostname every installed
    // APK calls. The engine's worker already builds all three (runModel, runVision, the two-upstream
    // router), so it runs here unmodified; this file adds only what the live name has always added —
    // the pinned Artesunate rescue when inference fails on the hospital's one protocol-pinned condition.
    const engine = (req) => engineWorker.fetch(req, env, ctx);

    if (method === "POST" && (path === "/" || path === "/api" || path === "/ask")) {
      // Read the body once and replay it: the engine parses the request itself, and the rescue below
      // needs the same bytes when the provider fails.
      const raw = await request.text();

      // No upstream at all (local run, no Workers AI binding, no Groq secret): the edge contract — the
      // pinned severe-malaria protocol answers unconditionally, in the dual envelope the app reads.
      // With an upstream present the engine answers, and only a *pinned-condition* failure is rescued.
      if (!(Boolean(env && env.AI) || groqConfigured(env))) {
        let payload;
        try {
          payload = JSON.parse(raw);
        } catch {
          return json({ response: "الحمولة ليست JSON صالحاً.", status: "error" }, 400);
        }
        const asked = extractQuestion(payload);
        if (typeof asked !== "string" || !asked.trim()) {
          return json({ response: "الحقل prompt أو messages مطلوب وغير فارغ.", status: "error" }, 400);
        }
        const pinned = pinnedCondition(asked.trim());
        return json(
          dualEnvelope(MALARIA_PROTOCOL_AR, { condition: pinned ? pinned.id : null })
        );
      }
      const res = await engine(new Request(request.url, { method: "POST", headers: request.headers, body: raw }));
      if (res.status < 400) return res;
      // 429 included: a metered upstream is an inference failure like any other, and the hospital's rule
      // for its one protocol-pinned condition is that the dose goes out anyway — with the cause attached.
      if (res.status >= 500 || res.status === 429) {
        // The provider failed (502/504) or no upstream was reachable (503). For the hospital's one
        // protocol-pinned condition the dose still goes out; every other question keeps the engine's
        // honest error instead of a malaria answer it never asked for.
        let question = "";
        try {
          question = extractQuestion(JSON.parse(raw)) || "";
        } catch {
          return res; // the engine already answered 400/413 — nothing to rescue
        }
        const condition = pinnedCondition(question);
        if (condition) {
          // The provider's own words, already key-redacted by `runCompletion`, travel with the rescue.
          // Without this the live failures of 2026-12-13 were indistinguishable from a healthy pinned
          // answer: the dose was right and nothing said that Groq had refused, or why.
          const upstreamError = await res.text().catch(() => "");
          const cause = (() => {
            try { return JSON.parse(upstreamError) || {}; } catch { return {}; }
          })();
          return json(
            dualEnvelope(MALARIA_PROTOCOL_AR, {
              condition: condition.id,
              fallback: "pinned-protocol",
              upstream_error: String(upstreamError).slice(0, 600),
              // Lifted, not buried: a client that reads only the top level still learns that the delay is
              // a quota and how long the provider asked for.
              ...(cause.rate_limited ? { rate_limited: true, retry_after_ms: cause.retry_after_ms ?? null } : {}),
            })
          );
        }
      }
      return res;
    }

    // The simulator page, content negotiation, /v1/*, the vision route, 404/405 — the engine's.
    return engine(request);
  },
};
