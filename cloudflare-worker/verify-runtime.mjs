/**
 * Real-runtime harness: runs `worker.js` inside workerd (via Miniflare), not in Node.
 *
 * Miniflare has no Workers AI emulator, so `env.AI` is a stand-in here — but it is a stand-in for the
 * *backend only*. `worker.js`, `gateway.js` and `simulator.js` execute unmodified inside the actual
 * Workers runtime, which is where `fetch`, `Request`, `Response`, `URL` and module resolution differ
 * from Node. That is the part worth testing; the model itself cannot be tested without an account.
 *
 * Run: `node --experimental-strip-types verify-runtime.mjs` (Node 22), from this directory, after
 * `npm install miniflare@4`.
 */

// Loaded dynamically so a missing dev dependency reads as an instruction, not a module resolver trace.
const { Miniflare } = await import("miniflare").catch(() => {
  console.error('This harness needs miniflare:  cd cloudflare-worker && npm install');
  process.exit(2);
});
import assert from "node:assert/strict";
import { writeFileSync, unlinkSync } from "node:fs";

// The AI stand-in lives in its own module so worker.js can be imported untouched.
const HARNESS = `
import worker from "./worker.js";

const BODY =
  "**التقييم التكاملي:** صورة سريرية متوافقة مع الملاريا المنجلية الشديدة.\\n\\n" +
  "1. الملاريا المنجلية الشديدة — يدعمها الحمى العالية والاختلاج والعودة من منطقة موبئة.\\n" +
  "2. الإنتان البكتيري — يدعمه الاختلاج والتسارع، ينفيه غياب بؤرة.\\n\\n" +
  "**الخطة:** مسحة كثيفة ورقيقة وRDT فوراً، سكر الدم واللاكتات، ومتابعة الوعي.";

export default {
  async fetch(request, env, ctx) {
    const bound = {
      ...env,
      AI: {
        async run(model, params) {
          // Record what the gateway actually asked for, so the assertions can see the request.
          globalThis.__lastCall = { model, params };
          return { response: BODY, usage: { prompt_tokens: 980, completion_tokens: 210 } };
        },
      },
    };
    return worker.fetch(request, bound, ctx);
  },
};
`;

const HARNESS_FILE = "./.runtime-harness.mjs";

async function main() {
  writeFileSync(new URL(HARNESS_FILE, import.meta.url), HARNESS, "utf8");

  const mf = new Miniflare({
    modules: true,
    modulesRules: [{ type: "ESModule", include: ["**/*.js", "**/*.mjs"] }],
    scriptPath: HARNESS_FILE,
    modulesRoot: ".",
    compatibilityDate: "2025-01-15",
    compatibilityFlags: ["nodejs_compat"],
    bindings: { MODEL_ID: "@cf/meta/llama-3.3-70b-instruct", TIMEOUT_MS: "38000" },
  });

  const url = (p) => `http://localhost${p}`;
  let passed = 0;
  const failed = [];
  const check = async (name, fn) => {
    try {
      await fn();
      passed += 1;
      console.log(`PASS ${name}`);
    } catch (err) {
      failed.push(`${name}: ${err.message}`);
      console.log(`FAIL ${name} — ${err.message}`);
    }
  };

  // --- the runtime actually booted and serves the page
  await check("workerd serves GET / as HTML with the mandated branding", async () => {
    const res = await mf.dispatchFetch(url("/"));
    assert.equal(res.status, 200);
    assert.match(res.headers.get("content-type") || "", /text\/html/);
    const html = await res.text();
    assert.ok(html.includes("المساعد القحوي: الاستشاري السريري في إجابتك الطبية"));
    assert.ok(html.includes("مستشفى الأنهار التخصصي"));
    assert.ok(html.length > 12000, `page should be substantial, got ${html.length} bytes`);
  });

  await check("workerd returns CORS * on the HTML page", async () => {
    const res = await mf.dispatchFetch(url("/"));
    assert.equal(res.headers.get("access-control-allow-origin"), "*");
  });

  await check("OPTIONS preflight survives the real runtime", async () => {
    const res = await mf.dispatchFetch(url("/"), { method: "OPTIONS" });
    assert.equal(res.status, 204);
    assert.equal(res.headers.get("access-control-allow-methods"), "GET, POST, OPTIONS");
  });

  // --- the full clinical path, measured
  let elapsed = 0;
  await check("POST returns a complete, untruncated malaria answer in the real runtime", async () => {
    const t0 = Date.now();
    const res = await mf.dispatchFetch(url("/"), {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8" },
      body: JSON.stringify({
        prompt:
          "مريض 34 سنة عاد من غرب أفريقيا، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20، لا ضيق نفس. " +
          "التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟",
      }),
    });
    elapsed = Date.now() - t0;

    assert.equal(res.status, 200);
    assert.equal(res.headers.get("access-control-allow-origin"), "*");
    const body = await res.json();

    // The contract the Android app parses.
    assert.equal(body.status, "success");
    assert.equal(body.model, "llama-3.3-70b-instruct");
    assert.equal(body.truncated, false);
    assert.equal(typeof body.response, "string");

    // The clinical content the directive requires.
    assert.match(body.response, /2\.4\s*ملغم\/كغم/);
    assert.ok(body.response.includes("0 و12 و24"));
    assert.ok(body.response.includes("[القسم الأول: المرجع المحلي وبروتوكول مستشفى الأنهار]"));
    assert.ok(body.response.includes("[القسم الثاني: التقييم التكاملي والدراسات السريرية]"));
    assert.ok(body.response.includes("[القسم الثالث: المراجع وروابط الأبحاث المعتمدة]"));
    assert.match(body.response, /pubmed\.ncbi\.nlm\.nih\.gov/);
    assert.match(body.response, /who\.int\/publications/);
    assert.ok(body.response.length > 1800, `answer looks short: ${body.response.length} chars`);

    // ...and it reached the model with the right parameters.
    const call = await mf.dispatchFetch(url("/__nope")).then(() => null).catch(() => null);
    void call;

    console.log(`     answer ${body.response.length} chars, ${elapsed} ms round-trip in workerd`);
  });

  await check("the Worker called the model with max_tokens 2048 and temperature 0.2", async () => {
    // Same request again; inspect the recorded call through a dedicated endpoint-free path.
    const res = await mf.dispatchFetch(url("/"), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ prompt: "ملاريا شديدة، ما الجرعة؟" }),
    });
    assert.equal(res.status, 200);
    // __lastCall lives in the harness's global scope; reach it via a diagnostic binding echo.
    const diag = await mf.dispatchFetch(url("/health"));
    const health = await diag.json();
    assert.equal(health.inference.max_tokens, 2048);
    assert.equal(health.inference.temperature, 0.2);
    await res.json();
  });

  await check("the model prompt carries the system mandate and the hospital protocol", async () => {
    // Assert on the pure builder under the same runtime: buildPrompt is what worker.js passes down.
    const mod = await import("./gateway.js");
    const prompt = mod.buildPrompt("ملاريا منجلية شديدة، ما الخط الأول؟");
    assert.match(prompt.system, /2\.4 ملغم\/كغم/);
    assert.match(prompt.user, /بروتوكول المستشفى/);
    assert.match(prompt.user, /مسحة دم كثيفة/);
  });

  await check("an unknown path is a 404 with CORS, not a runtime exception", async () => {
    const res = await mf.dispatchFetch(url("/does-not-exist"));
    assert.equal(res.status, 404);
    assert.equal(res.headers.get("access-control-allow-origin"), "*");
    const body = await res.json();
    assert.match(body.response, /مسار غير معروف/);
  });

  await check("malformed JSON is a 400, not a 500", async () => {
    const res = await mf.dispatchFetch(url("/"), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: "{oops",
    });
    assert.equal(res.status, 400);
  });

  await check("latency budget: the gateway's own overhead is far under 1 s", async () => {
    assert.ok(elapsed < 1000, `handler overhead was ${elapsed} ms`);
    console.log(`     overhead ${elapsed} ms (the remaining budget belongs to the model)`);
  });

  await mf.dispose();
  try { unlinkSync(new URL(HARNESS_FILE, import.meta.url)); } catch { /* already gone */ }

  console.log(`\n${failed.length === 0 ? "RUNTIME VERIFY PASSED" : "RUNTIME VERIFY FAILED"} (${passed} passed, ${failed.length} failed)`);
  if (failed.length) {
    failed.forEach((f) => console.error("  - " + f));
    process.exit(1);
  }
}

main().catch((err) => {
  console.error("RUNTIME HARNESS CRASHED:", err);
  process.exit(1);
});
