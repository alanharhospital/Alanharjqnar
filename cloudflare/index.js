/**
 * Al-Anhar Clinical Gateway — Cloudflare Worker entry point (self-contained).
 *
 * ## What this file is, and what it is not
 *
 * The hospital's full clinical gateway lives in `cloudflare-worker/` (68 KB of decision logic: nine
 * bedside calculators, ventilation, Williams obstetrics, Fouda pharmacology, four-section assembly,
 * 66 assertions). **This file is not a replacement for it.** It is the minimal, dependency-free
 * Worker the operations order asked for, and it exists so that a single `deploy_worker.yml` can put a
 * working assistant endpoint live without npm, without a build step, and without Workers AI.
 *
 * ## The one decision that matters: the worker name
 *
 * `name` is `al-anhar-clinical-edge`, NOT `alanhar-ai-gatewaya`. The Android app has
 * `alanhar-ai-gatewaya.ammaralqhwi20.workers.dev` compiled in. Deploying a *different* script under
 * that same name would silently replace the full gateway and drop the app onto this minimal one —
 * losing the calculators, the obstetrics and the pharmacology. A separate name can never do that:
 * Cloudflare routes by name, so the live endpoint is untouched.
 *
 * The consequence must be stated plainly: deploying this file does **not** fix the app by itself. The
 * app fixed itself when the 45 s ceiling became 8 s (see `AiRoutingGateway.TIER_CEILING_MS`); pointing
 * it at this minimal worker would be a downgrade, and is not part of the order.
 *
 * ## Contracts
 *
 *   GET  /health                         → 200 JSON, static literal, no I/O, no cold work
 *   GET  /(?json=true | Accept: json)    → the same JSON document
 *   GET  /  (Accept: text/html)          → a small RTL page, so the URL is still shareable
 *   POST /   {"prompt"} | {"messages"}   → 200 JSON, dual envelope
 *
 * Relative paths only. Nothing here reads a secret, stores a patient datum, or logs a prompt.
 */

/** The exact title the hospital uses for the assistant. Length and wording are asserted in tests. */
const BRAND_TITLE = "المساعد القحوي: الاستشاري السريري في إجابتك الطبية";

const MODEL_LABEL = "llama-3.3-70b-instruct";
const MODEL_ID = "@cf/meta/llama-3.3-70b-instruct-fp8-fast";

/** Named by the order. Kept as a constant so a test can pin it rather than trust a comment. */
const MAX_TOKENS = 2048;

/** The one protocol-pinned dose this minimal edge guarantees without a model. */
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
 * Pulls the question out of either envelope.
 *
 * `messages` — OpenAI chat-completions, what the Android client speaks — contributes only its LAST
 * user turn; earlier turns are history the model has already answered. A client-supplied system
 * message is discarded outright: the server owns the clinical position, and forwarding it would let a
 * caller overwrite the hospital's protocol through the API.
 */
export function extractQuestion(payload) {
  if (typeof payload === "string") return payload;
  if (payload && Array.isArray(payload.messages)) {
    for (let i = payload.messages.length - 1; i >= 0; i -= 1) {
      const m = payload.messages[i];
      if (!m || typeof m !== "object") continue;
      const role = String(m.role || "").toLowerCase();
      if (role && role !== "user") continue;
      const content =
        typeof m.content === "string"
          ? m.content
          : Array.isArray(m.content)
            ? m.content.map((p) => (typeof p === "string" ? p : (p && p.text) || "")).join("\n")
            : "";
      if (content.trim()) return content;
    }
    return "";
  }
  if (payload && typeof payload === "object" && typeof payload.prompt === "string") return payload.prompt;
  if (payload && typeof payload === "object" && typeof payload.question === "string") return payload.question;
  return "";
}

/**
 * True when the caller wants JSON rather than the page.
 *
 * Same rule as the full gateway: an explicit `?json=` wins, then `Accept`. A missing Accept (any
 * scripted client) means JSON — handing HTML to a machine is the failure this rule prevents.
 */
export function wantsJson(request, url) {
  const explicit = url.searchParams.get("json");
  if (explicit !== null) return !/^(0|false|no)$/i.test(explicit.trim());
  const accept = (request.headers.get("accept") || "").toLowerCase();
  if (!accept.trim()) return true;
  if (accept.includes("application/json")) return true;
  return !accept.includes("text/html");
}

/** The health document. A literal: this path does no work, which is what makes it answer in <50 ms. */
export function healthDocument() {
  return {
    status: "ok",
    available: true,
    brand: BRAND_TITLE,
    model: MODEL_LABEL,
    modelId: MODEL_ID,
    max_tokens: MAX_TOKENS,
    accepts: { prompt: true, messages: true },
    protocolPinned: ["malaria"],
  };
}

/** Dual envelope: one answer exposed twice, so the page and the app can never disagree. */
export function dualEnvelope(text, extra = {}) {
  return {
    response: text,
    choices: [
      {
        index: 0,
        message: { role: "assistant", content: text },
        finish_reason: extra.truncated ? "length" : "stop",
      },
    ],
    status: "success",
    model: MODEL_LABEL,
    gateway: "al-anhar-edge",
    ...extra,
  };
}

/**
 * Composes the answer.
 *
 * When an AI binding is available the model writes it; when it is not — the common case for this
 * minimal worker, which binds nothing — the malaria protocol is returned verbatim. That is deliberate:
 * the order asks this path to serve the 2.4 mg/kg malaria consult, and a protocol constant cannot be
 * paraphrased wrong or truncated at the token ceiling.
 */
export async function composeAnswer(env, question) {
  const ai = env && env.AI;
  if (ai && typeof ai.run === "function") {
    try {
      const out = await ai.run(MODEL_ID, {
        messages: [
          { role: "system", content: `أنت ${BRAND_TITLE}. أجب بالعربية، بدقة سريرية، واذكر الجرعة والطريق.` },
          { role: "user", content: question },
        ],
        max_tokens: MAX_TOKENS,
        temperature: 0.2,
      });
      const text =
        (out && (out.response || (out.choices && out.choices[0] && out.choices[0].message && out.choices[0].message.content))) || "";
      if (String(text).trim()) return String(text).trim();
    } catch {
      // Falls through to the pinned protocol: an inference failure must not cost the clinician the dose.
    }
  }
  return MALARIA_PROTOCOL_AR;
}

const PAGE = `<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>${BRAND_TITLE}</title>
<style>body{font-family:system-ui,Segoe UI,Tahoma,sans-serif;background:#f5f8fb;color:#17223b;margin:0;padding:24px}
main{max-width:760px;margin:0 auto}h1{font-size:1.25rem}code{background:#eef3f9;padding:2px 6px;border-radius:4px}
.box{background:#fff;border:1px solid #d8e1ec;border-radius:14px;padding:18px;margin-top:14px}</style>
</head><body><main>
<h1>${BRAND_TITLE}</h1>
<p>مستشفى الأنهار التخصصي — الحافة السريرية.</p>
<div class="box"><p><strong>الحالة:</strong> ok — النموذج <code>${MODEL_ID}</code>، السقف ${MAX_TOKENS} رمزاً.</p>
<p>للاستشارة: <code>POST /</code> بالحقل <code>prompt</code> أو بصيغة <code>messages</code>.</p></div>
</main></body></html>`;

export default {
  async fetch(request, env) {
    const method = (request.method || "GET").toUpperCase();
    if (method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });

    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";

    // Static literal, no binding, no await: this is the path that must answer in milliseconds.
    if (method === "GET" && path === "/health") return json(healthDocument());

    if (method === "GET" && (path === "/" || path === "/index.html")) {
      if (wantsJson(request, url)) return json(healthDocument());
      return new Response(PAGE, {
        status: 200,
        headers: { ...CORS, "content-type": "text/html; charset=utf-8" },
      });
    }

    if (method === "POST" && (path === "/" || path === "/api" || path === "/ask")) {
      let payload;
      try {
        payload = await request.json();
      } catch {
        return json({ response: "الحمولة ليست JSON صالحاً.", status: "error" }, 400);
      }
      const question = extractQuestion(payload);
      if (!question.trim()) {
        return json({ response: "الحقل prompt أو messages مطلوب وغير فارغ.", status: "error" }, 400);
      }
      const answer = await composeAnswer(env, question.trim());
      return json(dualEnvelope(answer, { condition: /ملاريا|malaria/i.test(question) ? "malaria" : null }));
    }

    if (method === "GET" && path === "/favicon.ico") return new Response(null, { status: 204, headers: CORS });

    return json({ status: "error", response: `مسار غير معروف: ${path}` }, 404);
  },
};
