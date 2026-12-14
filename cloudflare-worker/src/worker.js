/**
 * Al-Anhar Clinical Gateway — Worker entry point.
 *
 * Everything with a decision in it lives in `gateway.js`; this file only binds the runtime to it. That
 * split exists so the clinical mandate and the response contract can be executed and asserted on any
 * machine (`node verify-gateway.mjs`) without a Cloudflare account, a token, or a network call.
 *
 * Bindings expected (see wrangler.toml):
 *   env.AI            — Workers AI, `[ai] binding = "AI"`
 *   env.CAPSULES      — optional KV; `GET /capsules/{key}` serves from it. Absent is a 503 that says so,
 *                       not a 404: "not uploaded yet" and "no such disease" are different answers.
 *   env.MODEL_ID      — optional; defaults to the Llama 3.3 70B id
 *   env.TIMEOUT_MS    — optional; defaults to 38 s, below the app's 40 s read timeout
 */

import { SIMULATOR_HTML } from "./simulator.js";
import { DEFAULT_TIMEOUT_MS, INFERENCE, MODEL_ID, handleRequest } from "./gateway.js";

export default {
  async fetch(request, env) {
    const modelId = (env && env.MODEL_ID) || MODEL_ID;

    return handleRequest(request, {
      simulatorHtml: SIMULATOR_HTML,
      modelId,
      timeoutMs: Number(env && env.TIMEOUT_MS) || DEFAULT_TIMEOUT_MS,
      // Optional: no KV binding means the capsule route answers 503 with the fix in the body.
      capsules: env && env.CAPSULES,
      // The binding is absent in a local run, and `handleRequest` turns that into a 503 with a message
      // that names the fix rather than a stack trace.
      runModel: env && env.AI
        ? ({ prompt, system }) =>
            env.AI.run(modelId, {
              messages: [
                { role: "system", content: system },
                { role: "user", content: prompt },
              ],
              // Named by the directive: 2048 tokens is the truncation fix, 0.2 the determinism fix.
              max_tokens: INFERENCE.max_tokens,
              temperature: INFERENCE.temperature,
            })
        : undefined,
    });
  },
};
