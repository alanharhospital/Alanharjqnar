/**
 * Al-Anhar Clinical Gateway — Worker entry point.
 *
 * Everything with a decision in it lives in `gateway.js`; this file only binds the runtime to it. That
 * split exists so the clinical mandate and the response contract can be executed and asserted on any
 * machine (`node verify-gateway.mjs`) without a Cloudflare account, a token, or a network call.
 *
 * Bindings expected (see wrangler.toml):
 *   env.AI            — Workers AI, `[ai] binding = "AI"`
 *   env.GROQ_API_KEY  — optional secret; when present, Groq answers first (PR-016)
 *   env.MODEL_ID      — optional; defaults to the Llama 3.3 70B id
 *   env.MODEL_FALLBACKS — optional comma-separated ids used only when the primary is saturated
 *   env.VISION_MODEL_ID — optional; defaults to the Workers AI llama-3.2 vision id (PR-013)
 *   env.TIMEOUT_MS    — optional; defaults to 38 s, below the app's 40 s read timeout
 */

import { SIMULATOR_HTML } from "./simulator.js";
import { DEFAULT_TIMEOUT_MS, INFERENCE, MODEL_FALLBACKS, MODEL_ID, handleRequest } from "./gateway.js";
import { VISION_MODEL_ID } from "./vision-clinical.js";

/** Whether a Workers AI result carries any text this Worker can read. */
function hasText(result) {
  if (result == null) return false;
  if (typeof result === "string") return result.trim().length > 0;
  for (const key of ["response", "description", "text", "output"]) {
    if (typeof result[key] === "string" && result[key].trim()) return true;
  }
  const content = result.choices && result.choices[0] && result.choices[0].message;
  return Boolean(content && typeof content.content === "string" && content.content.trim());
}

/**
 * A refusal that means "this model is busy", not "this request is wrong".
 *
 * Workers AI signals saturation in a handful of shapes (`capacity`, `overloaded`, `429`, `5009`, a bare
 * 5xx text). Everything else — a bad prompt, an auth problem, a quota ceiling — is *not* retried here:
 * a different model does not fix a quota, and retrying one would only spend the clinician's time twice.
 */
export function isSaturation(err) {
  const text = `${(err && err.name) || ""} ${(err && err.message) || ""} ${(err && err.code) || ""}`;
  return /capacity|overload|busy|rate.?limit|429|5009|5004|temporarily unavailable|try again/i.test(text);
}

/**
 * Runs the primary model, and on saturation only, the fallbacks in order (PR-015).
 *
 * The whole chain lives inside the caller's single `withTimeout`, so the 38 s server budget still bounds
 * it: two fast saturation errors and one real answer cost less than one slow success, and nothing here
 * can extend the request past what the app is waiting for.
 */
export async function runWithModelFallback(env, models, args, log) {
  let lastError = null;
  for (const model of models) {
    try {
      const result = await env.AI.run(model, args);
      if (hasText(result) || models.length === 1) return { result, model };
      // An empty completion is not saturation; it is a model-level answer. Report it as the primary's,
      // so the caller's "empty completion" handling keeps working and the envelope stays honest.
      return { result, model };
    } catch (err) {
      lastError = err;
      if (!isSaturation(err)) throw err;
      const next = models[models.indexOf(model) + 1];
      if (next) log(`model ${model} saturated (${(err && err.message) || err}); trying ${next}`);
    }
  }
  throw lastError || new Error("no model available");
}

// ---------------------------------------------------------------------------------------------
// PR-016 — the Groq upstream
// ---------------------------------------------------------------------------------------------
//
// The hospital now has two ways to answer. Groq runs a 70B for free from its own datacentres, and the
// Workers AI binding is the fallback that needs no third party. The order is deliberate: Groq first
// because it is not subject to the free-neuron ceiling that has been returning 4006 on this account,
// Workers AI second because it is the hospital's own binding and has never needed a key.
//
// What this file promises:
//   * the key is read from `env.GROQ_API_KEY` only — never a constant, never a var, never logged;
//   * a Groq failure of any kind (missing key, 429, 5xx, empty completion, timeout) is turned into the
//     *same* kind of event the caller already handles, and the call continues to Workers AI;
//   * the answer names the upstream that produced it, because a clinician's transcript and a reviewer's
//     audit should never have to guess which model wrote a dose.

export const GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions";
/**
 * The model Groq actually serves to a free key (2026-12).
 *
 * `llama-3.3-70b-versatile` was the obvious choice and it is **retired**: Groq shut it down for free and
 * developer tiers on 2026-08-16, and a request that names it returns 404 `model_not_found` — which is
 * exactly what the first live deploy of this PR hit, from the deployed worker, with the key present:
 *
 *     no upstream answered — groq: Groq HTTP 404: {"code":"model_not_found"} | workers_ai: 4006 …
 *
 * That error is the reason this list is not a single string. Groq names `openai/gpt-oss-120b` as the
 * replacement for the 70B, and `openai/gpt-oss-20b` as the lighter production sibling; both are production
 * models on Groq's own catalogue. The second is tried **only** when the first answers "no such model", so
 * a future retirement costs one extra request instead of every consultation.
 */
export const GROQ_MODELS = Object.freeze(["openai/gpt-oss-120b", "openai/gpt-oss-20b"]);
export const GROQ_MODEL = GROQ_MODELS[0];

/** Every model this deployment will try, in order: `env.GROQ_MODEL` first when an operator pins one. */
export function groqModels(env) {
  const pinned = env && typeof env.GROQ_MODEL === "string" ? env.GROQ_MODEL.trim() : "";
  if (!pinned) return [...GROQ_MODELS];
  return [pinned, ...GROQ_MODELS.filter((m) => m !== pinned)];
}

/** Reasoning models spend completion tokens thinking; the four sections must not be what gets cut. */
export function isGroqReasoningModel(model) {
  return /gpt-oss|qwen3|muse-spark|minimax/i.test(String(model || ""));
}

/** Same clinical mandate and the same sampling pair as the Workers AI tier (PR-015/016). */
export const GROQ_INFERENCE = Object.freeze({
  max_tokens: INFERENCE.max_tokens,
  temperature: 0.25,
  top_p: 0.9,
});

/**
 * The request body for one model.
 *
 * `reasoning_effort: "low"` is sent only to the models Groq documents as supporting it, and only to keep
 * the thinking inside the 2048-token budget this hospital pinned in PR-015 — a reasoning model left at
 * its default effort would spend the budget on thoughts and truncate the dose.
 */
export function groqRequestBody(model, messages) {
  return {
    model,
    messages,
    ...GROQ_INFERENCE,
    ...(isGroqReasoningModel(model) ? { reasoning_effort: "low" } : {}),
  };
}
/**
 * Groq's own budget, inside the request's single 38 s `withTimeout`.
 *
 * 22 s leaves ~16 s for the Workers AI fallback: long enough for a saturated 70B to answer on a second
 * upstream, short enough that a hung Groq socket cannot consume the whole window before the fallback
 * starts.
 */
export const GROQ_TIMEOUT_MS = 22_000;

/** Whether this deployment can reach Groq at all. A blank secret means "not provisioned", not "broken". */
export function groqConfigured(env) {
  return typeof (env && env.GROQ_API_KEY) === "string" && env.GROQ_API_KEY.trim().length > 0;
}

/** A Groq refusal, carrying the HTTP status so the caller can tell a rate limit from a bad request. */
export class GroqUpstreamError extends Error {
  constructor(message, { status = 0, retryable = false, code = null, retryAfterMs = null } = {}) {
    super(message);
    this.name = "GroqUpstreamError";
    this.status = status;
    this.retryable = retryable;
    /** Groq's own `retry-after`, in milliseconds, when a 429 carried one. */
    this.retryAfterMs = retryAfterMs;
    /** Groq's own machine code (`model_not_found`, `rate_limit_exceeded`, …) when the body carried one. */
    this.code = code;
  }
}

/** Pull `error.code` out of an OpenAI-compatible error body, tolerating a body that is not JSON. */
export function groqErrorCode(text) {
  try {
    const doc = JSON.parse(text);
    const code = doc && doc.error && doc.error.code;
    return typeof code === "string" ? code : null;
  } catch {
    return null;
  }
}

/** Never let a secret travel inside an error string, even if a provider echoes it back. */
function redact(text, secret) {
  const s = String(text || "");
  if (!secret) return s;
  return s.split(secret).join("[redacted]");
}

/** `choices[0].message.content`, tolerant of an OpenAI-compatible body with a missing field. */
export function groqText(doc) {
  const choices = doc && doc.choices;
  if (!Array.isArray(choices) || choices.length === 0) return "";
  const message = choices[0] && choices[0].message;
  if (!message || typeof message.content !== "string") return "";
  return message.content.trim();
}

/**
 * One Groq completion.
 *
 * `fetchImpl` is injectable so the whole upstream can be executed in `node verify-gateway.mjs` with no
 * network and no account — the same reason the Workers AI binding is injected one layer up.
 */
export async function runGroq(
  env,
  { messages },
  { fetchImpl = fetch, timeoutMs = GROQ_TIMEOUT_MS, model = null } = {}
) {
  const key = groqConfigured(env) ? env.GROQ_API_KEY.trim() : "";
  if (!key) throw new GroqUpstreamError("Groq upstream is not configured (env.GROQ_API_KEY is empty).");
  const target = model || groqModels(env)[0];

  let response;
  try {
    response = await fetchImpl(GROQ_ENDPOINT, {
      method: "POST",
      headers: {
        "content-type": "application/json",
        accept: "application/json",
        authorization: `Bearer ${key}`,
      },
      body: JSON.stringify(groqRequestBody(target, messages)),
      signal: AbortSignal.timeout(Math.max(1_000, Number(timeoutMs) || GROQ_TIMEOUT_MS)),
    });
  } catch (err) {
    // A DNS/TLS/abort failure is a transport fact, not a clinical one. No key, no URL in the message.
    throw new GroqUpstreamError(`Groq transport failed: ${redact((err && err.message) || err, key)}`, {
      retryable: true,
    });
  }

  if (!response.ok) {
    const body = await response.text().catch(() => "");
    const code = groqErrorCode(body);
    const retryAfter = Number(response.headers && response.headers.get ? response.headers.get("retry-after") : NaN);
    throw new GroqUpstreamError(
      // 400 characters, not 160: the live 429s of 2026-12-13 were cut mid-sentence at "on tokens per",
      // which hid whether the limit was per minute or per day — the one fact that decides what to do.
      `Groq HTTP ${response.status}${body ? `: ${redact(body.slice(0, 400), key)}` : ""}`,
      {
        status: response.status,
        // A retired id is not a failure of *this* model's service, so it is not retried here — it is
        // answered by moving to the next id in the chain (see `runCompletion`).
        retryable: response.status === 429 || response.status >= 500,
        code,
        retryAfterMs: Number.isFinite(retryAfter) && retryAfter > 0 ? retryAfter * 1000 : null,
      }
    );
  }

  const doc = await response.json().catch(() => null);
  const text = groqText(doc);
  if (!text) throw new GroqUpstreamError("Groq returned an empty completion.", { status: response.status, retryable: true });
  return { result: { response: text }, provider: "groq", model: target };
}

/**
 * Groq first, Workers AI second.
 *
 * The failure of the first is *appended* to the second's, so a request that ends with no answer can say
 * why both upstreams refused instead of quoting only the last one — the diagnostic bug the old cascade
 * had (it printed the fallback's timeout in place of the real cause).
 */
export async function runCompletion(
  env,
  { messages, models, inference },
  { fetchImpl = fetch, timeoutMs = GROQ_TIMEOUT_MS, log = () => {} } = {}
) {
  const failures = [];
  /** The provider's own refusals that carried a `retry-after`, kept for the caller's envelope. */
  const rateLimits = [];

  if (groqConfigured(env)) {
    // One walk of the chain: a retired id and a per-model rate limit both move to the next id; anything
    // else (transport, 5xx, empty completion) goes straight to Workers AI.
    const groqChain = groqModels(env);
    for (const candidate of groqChain) {
      try {
        return await runGroq(env, { messages }, { fetchImpl, timeoutMs, model: candidate });
      } catch (err) {
        // Groq enforces rate limits per model, so a 429 on one id is worth one attempt on the next —
        // but only one walk of the chain: a key that is out of quota everywhere must not be asked four
        // times. A transport failure or a 5xx goes straight to Workers AI.
        const gone = err && (err.code === "model_not_found" || err.status === 404);
        const limited = err && (err.status === 429 || err.code === "rate_limit_exceeded");
        const detail = (err && err.message) || err;
        if (err && err.retryAfterMs) rateLimits.push({ model: candidate, retryAfterMs: err.retryAfterMs });
        const tried = failures.length + 1;
        if ((gone || limited) && tried < groqChain.length) {
          failures.push(`groq:${candidate}: ${detail}`);
          log(`groq ${gone ? "does not serve" : "rate-limits"} ${candidate} (${detail}); trying the next id`);
          continue;
        }
        failures.push(`groq: ${detail}`);
        log(`groq upstream failed (${detail}); falling back to Workers AI`);
        break;
      }
    }
  }

  if (env && env.AI) {
    try {
      const { result, model } = await runWithModelFallback(env, models, { messages, ...inference }, log);
      return { result, provider: "workers_ai", model };
    } catch (err) {
      failures.push(`workers_ai: ${(err && err.message) || err}`);
    }
  } else {
    failures.push("workers_ai: the AI binding is not attached to this deployment");
  }

  const error = new Error(`no upstream answered — ${failures.join(" | ")}`);
  error.code = "UPSTREAM_UNAVAILABLE";
  // The facts a clinician's client can act on, without parsing a sentence: was the refusal a quota, and
  // how long did the provider itself say to wait. Groq's free tier is metered per minute (TPM 8000 on
  // gpt-oss-120b, measured live on 2026-12-13), so "retry in 30 s" is a real instruction.
  error.rateLimited = failures.some((f) => /429|rate limit/i.test(f));
  const waits = rateLimits.map((r) => r.retryAfterMs).filter((v) => typeof v === "number" && v > 0);
  error.retryAfterMs = waits.length ? Math.max(...waits) : null;
  throw error;
}

export default {
  async fetch(request, env) {
    const modelId = (env && env.MODEL_ID) || MODEL_ID;
    // An operator can replace the chain without a code change; an empty value means "primary only".
    const modelFallbacks = env && typeof env.MODEL_FALLBACKS === "string"
      ? env.MODEL_FALLBACKS.split(",").map((id) => id.trim()).filter(Boolean)
      : MODEL_FALLBACKS;
    const visionModelId = (env && env.VISION_MODEL_ID) || VISION_MODEL_ID;

    return handleRequest(request, {
      simulatorHtml: SIMULATOR_HTML,
      modelId,
      timeoutMs: Number(env && env.TIMEOUT_MS) || DEFAULT_TIMEOUT_MS,
      // The binding is absent in a local run, and `handleRequest` turns that into a 503 with a message
      // that names the fix rather than a stack trace.
      modelFallbacks,
      // PR-019 — the capsule vault. Passed as the *binding*, not as data: the engine decides what to read
      // and treats every failure as "no capsule", so a cold or evicted key cannot cost a clinician the
      // protocol that stands on its own constants.
      capsules: env && env.CAPSULES,
      capsulesBound: Boolean(env && env.CAPSULES),
      capsulesNamespace: (env && env.CAPSULES_NAMESPACE) || null,
      // PR-016 — the deployment's upstreams, named for /health. Booleans and model ids only.
      groqConfigured: groqConfigured(env),
      groqModel: GROQ_MODEL,
      runModel: env && (env.AI || groqConfigured(env))
        ? async ({ prompt, system }) =>
            runCompletion(
              env,
              {
                messages: [
                  { role: "system", content: system },
                  { role: "user", content: prompt },
                ],
                models: [modelId, ...modelFallbacks],
                // PR-015: 2048 tokens is the truncation fix; 0.25 / 0.9 is the fluency-without-drift
                // pair. The same numbers are sent to Groq (GROQ_INFERENCE), so the mandate and the
                // sampling cannot differ between upstreams.
                inference: {
                  max_tokens: INFERENCE.max_tokens,
                  temperature: INFERENCE.temperature,
                  top_p: INFERENCE.top_p,
                },
              },
              { log: (message) => console.log(message) }
            )
        : undefined,
      // PR-013 — the same binding, a different task: a byte array and a reading protocol. The image is
      // passed as a plain array of bytes because that is the shape the Workers AI vision binding takes;
      // nothing here composes prompts, so the reading protocol stays in `vision-clinical.js` where it can
      // be asserted.
      runVision: env && env.AI
        ? async ({ image, system, prompt }) => {
            const bytes = Array.from(image);
            // The vision model takes a *prompt and an image*, not a chat envelope with a system turn.
            // The reading protocol is appended rather than dropped: it is the whole clinical mandate.
            const first = await env.AI.run(visionModelId, {
              prompt: `${system}\n\n${prompt}`,
              image: bytes,
              max_tokens: INFERENCE.max_tokens,
              temperature: INFERENCE.temperature,
            });
            // One retry, and only when nothing textual came back: Workers AI vision models have shipped
            // under two input shapes (`{prompt,image}` and a `messages` envelope), and a reading returned
            // under the other shape is indistinguishable from an empty one at this layer.
            if (hasText(first)) return first;
            return env.AI.run(visionModelId, {
              messages: [
                { role: "system", content: system },
                { role: "user", content: prompt },
              ],
              image: bytes,
              max_tokens: INFERENCE.max_tokens,
              temperature: INFERENCE.temperature,
            });
          }
        : undefined,
    });
  },
};
