/**
 * Serves the gateway on a real port under workerd, so `curl` can hit it the way the clinic will.
 *
 * `node serve-local.mjs [port]` — then, in another shell:
 *
 *   curl -s -X POST http://127.0.0.1:8787/ \
 *     -H 'Content-Type: application/json; charset=utf-8' \
 *     -d '{"prompt":"ملاريا منجلية شديدة بعد عودة من غرب أفريقيا، SpO2 97%، ما الخط الأول وجرعته؟"}' \
 *     | python3 -m json.tool
 *
 * `env.AI` is a stand-in (there is no Workers AI without an account): it answers per specialty with a
 * realistic clinical body, so every byte *around* it — the four headings, the hospital protocol, the
 * references, the envelope — is produced by the real code path. What is proven here is the gateway; what
 * is not proven is the model's wording, which only a deployment can show.
 */

// Loaded dynamically so a missing dev dependency reads as an instruction, not a module resolver trace.
const { Miniflare } = await import("miniflare").catch(() => {
  console.error('This harness needs miniflare:  cd cloudflare-worker && npm install');
  process.exit(2);
});
import { writeFileSync, unlinkSync } from "node:fs";

const port = Number(process.argv[2]) || 8787;

const HARNESS = `
import worker from "./src/worker.js";
import { localAiBinding } from "./src/local-model.js";

export default {
  async fetch(request, env, ctx) {
    return worker.fetch(request, { ...env, AI: localAiBinding }, ctx);
  },
};
`;

const harnessPath = "./.serve-harness.mjs";
writeFileSync(new URL(harnessPath, import.meta.url), HARNESS, "utf8");

const mf = new Miniflare({
  modules: true,
  modulesRules: [{ type: "ESModule", include: ["**/*.js", "**/*.mjs"] }],
  scriptPath: harnessPath,
  modulesRoot: ".",
  compatibilityDate: "2025-01-15",
  compatibilityFlags: ["nodejs_compat"],
  bindings: { MODEL_ID: "@cf/meta/llama-3.3-70b-instruct", TIMEOUT_MS: "38000" },
  // 0.0.0.0 so the sandbox's preview proxy can reach it; 127.0.0.1 remains the local URL.
  host: process.env.HOST || "0.0.0.0",
  port,
});

await mf.ready;
console.log(`Gateway listening on http://127.0.0.1:${port}/  (workerd via Miniflare)`);
console.log("  GET  /        — the clinical simulator");
console.log("  GET  /health  — liveness and inference settings");
console.log("  POST /        — {\"prompt\": \"...\"}");

const shutdown = async () => {
  await mf.dispose();
  try { unlinkSync(new URL(harnessPath, import.meta.url)); } catch { /* gone */ }
  process.exit(0);
};
process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
