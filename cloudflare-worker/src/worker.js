/**
 * Al-Anhar Clinical Gateway — Worker entry point.
 *
 * Everything with a decision in it lives in `gateway.js`; this file only binds the runtime to it. That
 * split exists so the clinical mandate and the response contract can be executed and asserted on any
 * machine (`node verify-gateway.mjs`) without a Cloudflare account, a token, or a network call.
 *
 * Bindings expected (see wrangler.toml):
 *   env.AI            — Workers AI, `[ai] binding = "AI"`
 *   env.MODEL_ID      — optional; defaults to the Llama 3.3 70B id
 *   env.VISION_MODEL_ID — optional; defaults to the Workers AI llama-3.2 vision id (PR-013)
 *   env.TIMEOUT_MS    — optional; defaults to 38 s, below the app's 40 s read timeout
 */

import { SIMULATOR_HTML } from "./simulator.js";
import { DEFAULT_TIMEOUT_MS, INFERENCE, MODEL_ID, handleRequest } from "./gateway.js";
import { VISION_MODEL_ID } from "./vision-clinical.js";

export default {
  async fetch(request, env) {
    const modelId = (env && env.MODEL_ID) || MODEL_ID;
    const visionModelId = (env && env.VISION_MODEL_ID) || VISION_MODEL_ID;

    return handleRequest(request, {
      simulatorHtml: SIMULATOR_HTML,
      modelId,
      timeoutMs: Number(env && env.TIMEOUT_MS) || DEFAULT_TIMEOUT_MS,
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
      // PR-013 — the same binding, a different task: a byte array and a reading protocol. The image is
      // passed as a plain array of bytes because that is the shape the Workers AI vision binding takes;
      // nothing here composes prompts, so the reading protocol stays in `vision-clinical.js` where it can
      // be asserted.
      runVision: env && env.AI
        ? ({ image, system, prompt }) =>
            env.AI.run(visionModelId, {
              messages: [
                { role: "system", content: system },
                { role: "user", content: prompt },
              ],
              image: Array.from(image),
              max_tokens: INFERENCE.max_tokens,
              temperature: INFERENCE.temperature,
            })
        : undefined,
    });
  },
};
