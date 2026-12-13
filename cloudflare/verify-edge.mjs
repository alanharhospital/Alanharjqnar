/**
 * Contract tests for the minimal clinical edge worker.
 *
 * Run: node verify-edge.mjs     (from `cloudflare/`, no dependencies, no network)
 *
 * These are not decoration. The edge worker is deployed by a workflow that cannot execute the
 * Android suite, and its `name` field is one character away from replacing the full clinical
 * gateway. The checks below pin the three things that would do real damage if they drifted:
 * the worker name, the health document, and the malaria dose.
 */
import { readFileSync } from "node:fs";
import worker, { extractQuestion, healthDocument, dualEnvelope } from "./index.js";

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
// The single most dangerous field. The installed APK calls alanhar-ai-gatewaya, which is the FULL
// gateway; deploying this script under that name would silently downgrade every device.
const toml = readFileSync(new URL("./wrangler.toml", import.meta.url), "utf8");
const nameMatch = toml.match(/^name\s*=\s*"([^"]+)"/m);
const workerName = nameMatch ? nameMatch[1] : "";
check("name.declared", workerName.length > 0, workerName);
check("name.is.not.the.live.gateway", workerName !== "alanhar-ai-gatewaya", workerName);
check("name.is.edge", workerName === "al-anhar-clinical-edge", workerName);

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
// The order's bar is a sub-50 ms answer. A literal document must be far below that.
const t0 = performance.now();
for (let i = 0; i < 50; i += 1) await call(new Request("https://edge.test/health"));
const perCall = (performance.now() - t0) / 50;
check("health.fast", perCall < 5, `${perCall.toFixed(2)} ms/call locally`);

// ---------------------------------------------------------------- content negotiation
const page = await call(new Request("https://edge.test/", { headers: { accept: "text/html" } }));
check("negotiate.browser.html", /text\/html/.test(page.headers.get("content-type") || ""));
const bare = await call(new Request("https://edge.test/"));
check("negotiate.client.json", /application\/json/.test(bare.headers.get("content-type") || ""));
const explicit = await call(new Request("https://edge.test/?json=true", { headers: { accept: "text/html" } }));
check("negotiate.explicit.json", /application\/json/.test(explicit.headers.get("content-type") || ""));

// ---------------------------------------------------------------- POST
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

// ---------------------------------------------------------------- misc
check("options.204", (await call(new Request("https://edge.test/", { method: "OPTIONS" }))).status === 204);
check("unknown.path.404", (await call(new Request("https://edge.test/nope"))).status === 404);

// A model envelope must not be able to change the pinned protocol if inference fails.
const failingAi = { AI: { run: async () => { throw new Error("quota"); } } };
const fallback = await (await call(post({ prompt: "malaria" }), failingAi)).json();
check("inference.failure.keeps.dose", fallback.response.includes("2.4"));

// ---------------------------------------------------------------- report
const failed = results.filter((r) => !r.cond);
failed.forEach((r) => console.error(`FAIL ${r.name}  ${r.detail}`));
console.log(
  `${failed.length === 0 ? "EDGE VERIFY PASSED" : "EDGE VERIFY FAILED"} ` +
    `(${results.length - failed.length} passed, ${failed.length} failed)`
);
if (failed.length) process.exit(1);
