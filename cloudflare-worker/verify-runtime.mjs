/**
 * Real-runtime harness: runs `src/worker.js` inside workerd (via Miniflare), not in Node.
 *
 * Miniflare has no Workers AI emulator, so `env.AI` is a stand-in here — but it is a stand-in for the
 * *backend only*. The Worker, the gateway and the simulator execute unmodified inside the actual Workers
 * runtime, which is where `fetch`, `Request`, `Response`, `URL` and module resolution differ from Node.
 * That is the part worth testing; the model itself cannot be tested without an account.
 *
 * Run: `node verify-runtime.mjs` from this directory, after `npm install miniflare@4`.
 */

// Loaded dynamically so a missing dev dependency reads as an instruction, not a module resolver trace.
const { Miniflare } = await import("miniflare").catch(() => {
  console.error('This harness needs miniflare:  cd cloudflare-worker && npm install');
  process.exit(2);
});
import assert from "node:assert/strict";
import { writeFileSync, unlinkSync } from "node:fs";

// The AI stand-in is a real module (`src/local-model.js`), imported by the harness so the Worker itself
// stays untouched. It answers per specialty, so the assertions measure the real assembly path.
const HARNESS = `
import worker from "./src/worker.js";
import { localAiBinding } from "./src/local-model.js";

export default {
  async fetch(request, env, ctx) {
    return worker.fetch(request, { ...env, AI: localAiBinding }, ctx);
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

  const ask = (prompt, extra = {}) =>
    mf.dispatchFetch(url("/"), {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8" },
      body: JSON.stringify({ prompt, ...extra }),
    });

  const headings = [
    "[القسم الأول: التقييم السريري والتشخيص التفريقي الشامل]",
    "[القسم الثاني: الخطة العلاجية والجرعات الحسابية الدقيقة]",
    "[القسم الثالث: الاستقصاءات وترشيد الفحوصات الطبية ومنع الهدر]",
    "[القسم الرابع: المراجع المعتمدة وروابط الأدلة السريرية الحية]",
  ];

  // --- runtime + page
  await check("workerd serves GET / as HTML with the mandated branding", async () => {
    const res = await mf.dispatchFetch(url("/"), { headers: { accept: "text/html" } });
    assert.equal(res.status, 200);
    assert.match(res.headers.get("content-type") || "", /text\/html/);
    const html = await res.text();
    assert.ok(html.includes("المساعد القحوي: الاستشاري السريري في إجابتك الطبية"));
    assert.ok(html.includes("مستشفى الأنهار التخصصي"));
    assert.ok(html.length > 14000, `page should be substantial, got ${html.length} bytes`);
  });

  await check("workerd returns CORS * on the HTML page", async () => {
    const res = await mf.dispatchFetch(url("/"), { headers: { accept: "text/html" } });
    assert.equal(res.headers.get("access-control-allow-origin"), "*");
  });

  await check("OPTIONS preflight survives the real runtime", async () => {
    const res = await mf.dispatchFetch(url("/"), { method: "OPTIONS" });
    assert.equal(res.status, 204);
    assert.equal(res.headers.get("access-control-allow-methods"), "GET, POST, OPTIONS");
  });

  await check("/health reports the specialty map from the real runtime", async () => {
    const health = await mf.dispatchFetch(url("/health")).then((r) => r.json());
    assert.equal(health.inference.max_tokens, 2048);
    // PR-015 — the deployed shape, asserted from the real runtime rather than from a constant.
    assert.equal(health.inference.temperature, 0.25);
    assert.equal(health.inference.top_p, 0.9);
    assert.equal(health.specialties.length, 8, "six clinical + obstetrics + pharmacology");
    assert.ok(health.conditions >= 20, `expected the obstetrics/pharmacology conditions too, got ${health.conditions}`);
  });

  // --- one clinical case per specialty, end to end
  const cases = [
    {
      id: "malaria",
      prompt:
        "مريض 34 سنة عاد من غرب أفريقيا، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20، لا ضيق نفس. " +
        "التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟",
      specialty: "infectious",
      pinned: true,
      expect: [
        [/2\.4\s*ملغم\/كغم/, "artesunate 2.4 mg/kg"],
        [/0 و12 و24/, "the 0/12/24 schedule"],
        [/الكلوروكين \*\*لا\*\*/, "chloroquine prohibition"],
        [/لا يُطلب غاز الدم الشرياني/, "no routine ABG"],
        [/malaria/, "malaria reference"],
      ],
    },
    {
      id: "dka",
      prompt: "مريض 58 سنة، سكر 480، pH 7.12، بيكربونات 9، بوتاسيوم 5.4. حماض كيتوني سكري. ما الخطة؟",
      specialty: "internal",
      pinned: false,
      expect: [
        [/0\.1\s*وحدة\/كغم\/ساعة/, "weight-based insulin"],
        [/مل\/كغم/, "fluid rate per kg"],
        [/diabetesjournals/, "ADA reference"],
        [/ncbi\.nlm\.nih\.gov\/books\/\?term=/, "Bookshelf search"],
      ],
    },
    {
      id: "pediatrics",
      prompt: "طفل وزنه 12 كغم، حرارة 38.9. ما جرعة الباراسيتامول للجرعة والحد اليومي؟",
      specialty: "pediatrics",
      pinned: false,
      expect: [
        [/10[–-]15\s*ملغم\/كغم/, "per-kg range"],
        [/120[–-]180\s*ملغم/, "computed dose"],
        [/75\s*ملغم\/كغم\/يوم/, "daily maximum"],
        [/child/, "WHO child-health reference"],
      ],
    },
    {
      id: "sepsis",
      prompt: "مريض 61 سنة، ضغط 82/54، لاكتات 4.8، حرارة 38.7، بؤرة رئوية. رتّب الصدمة وحدّد الساعة الأولى.",
      specialty: "critical",
      pinned: false,
      expect: [
        [/30\s*مل\/كغم/, "30 mL/kg"],
        [/65\s*ملم زئبق/, "MAP target"],
        [/surviving-sepsis/, "SSC reference"],
      ],
    },
  ];

  for (const c of cases) {
    await check(`${c.id}: workerd returns the four sections in order`, async () => {
      const t0 = Date.now();
      const res = await ask(c.prompt);
      const ms = Date.now() - t0;
      assert.equal(res.status, 200);
      assert.equal(res.headers.get("access-control-allow-origin"), "*");
      const body = await res.json();
      assert.equal(body.status, "success");
      assert.equal(body.model, "llama-3.3-70b-instruct");
      assert.equal(body.truncated, false);
      assert.equal(body.specialty, c.specialty);
      assert.equal(body.protocol_pinned, c.pinned);

      const idx = headings.map((h) => body.response.indexOf(h));
      idx.forEach((i, n) => assert.ok(i >= 0, headingMissing(n)));
      for (let i = 1; i < idx.length; i += 1) assert.ok(idx[i] > idx[i - 1], "section order");
      for (const [re, why] of c.expect) assert.match(body.response, re, why);

      assert.ok(body.response.length > 700, `answer looks short: ${body.response.length}`);
      console.log(`     ${c.id}: ${body.response.length} chars, ${ms} ms round-trip`);
    });
  }

  await check("context injection works through the real runtime", async () => {
    const res = await ask("مريض 58 سنة حماض كيتوني سكري. ما الخطة؟", {
      context: "بروتوكول داخلي: أنسولين 0.1 وحدة/كغم/ساعة، وبوتاسيوم عند نزوله تحت 5.2.",
    });
    const body = await res.json();
    assert.equal(res.status, 200);
    assert.equal(body.context_items, 1);
    for (const h of headings) assert.ok(body.response.includes(h));
  });

  await check("an unknown path is a 404 with CORS, not a runtime exception", async () => {
    const res = await mf.dispatchFetch(url("/does-not-exist"));
    assert.equal(res.status, 404);
    assert.equal(res.headers.get("access-control-allow-origin"), "*");
  });

  await check("malformed JSON is a 400, not a 500", async () => {
    const res = await mf.dispatchFetch(url("/"), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: "{oops",
    });
    assert.equal(res.status, 400);
  });

  // --- PR-016: Groq as the first upstream, inside the real runtime -------------------------------
  //
  // `outboundService` stands in for api.groq.com, so the *Worker's own* fetch path, header assembly,
  // timeout and envelope attribution execute in workerd exactly as deployed. The secret is a fake
  // string and is only ever asserted as "present", never printed.
  const GROQ_FAKE_KEY = "gsk_runtime_fake_key_000000000000000000";
  const groqRequests = [];
  const groqBody = [
    "[القسم الأول: التقييم السريري والتشخيص التفريقي الشامل]",
    "**التقييم:** ملاريا منجلية شديدة مع اضطراب وعي — Harrison 22e, Chapter 224.",
    "",
    "[القسم الثاني: الخطة العلاجية والجرعات الحسابية الدقيقة]",
    "**العلاج:** أرتيسونات وريدية 2.4 ملغم/كغم عند 0 و12 و24 ساعة (WHO 2015).",
    "",
    "[القسم الثالث: الاستقصاءات وترشيد الفحوصات الطبية ومنع الهدر]",
    "**التحريات:** لطاخة دموية وRDT؛ لا حاجة لغاز دم شرياني بلا علامات ضائقة.",
  ].join("\n");

  const groqMf = new Miniflare({
    modules: true,
    modulesRules: [{ type: "ESModule", include: ["**/*.js", "**/*.mjs"] }],
    scriptPath: HARNESS_FILE,
    modulesRoot: ".",
    compatibilityDate: "2025-01-15",
    compatibilityFlags: ["nodejs_compat"],
    bindings: {
      MODEL_ID: "@cf/meta/llama-3.3-70b-instruct",
      TIMEOUT_MS: "38000",
      GROQ_API_KEY: GROQ_FAKE_KEY,
    },
    outboundService: async (request) => {
      groqRequests.push({ url: request.url, headers: request.headers, body: await request.text() });
      return new Response(JSON.stringify({ choices: [{ message: { content: groqBody } }] }), {
        status: 200,
        headers: { "content-type": "application/json" },
      });
    },
  });

  await check("PR-016: the deployed worker answers through Groq when the secret is bound", async () => {
    const res = await groqMf.dispatchFetch(url("/"), {
      method: "POST",
      headers: { "Content-Type": "application/json; charset=utf-8" },
      body: JSON.stringify({ prompt: "مريض 34 سنة، ملاريا منجلية شديدة. ما الخط الأول وجرعته؟" }),
    });
    const body = await res.json();
    assert.equal(res.status, 200);
    assert.equal(body.status, "success");
    assert.equal(body.provider, "groq", "the response names the upstream that answered");
    assert.equal(body.upstream_model, "openai/gpt-oss-120b");
    assert.equal(body.model, "llama-3.3-70b-instruct", "the public label stays as the clients know it");
    assert.equal(body.truncated, false);
    for (const h of headings.slice(0, 3)) assert.ok(body.response.includes(h), "sections survive the Groq path");
    assert.match(body.response, /2\.4\s*ملغم\/كغم/);

    assert.equal(groqRequests.length, 1, "exactly one upstream call, and it went to Groq");
    assert.ok(groqRequests[0].url.startsWith("https://api.groq.com/openai/v1/chat/completions"), groqRequests[0].url);
    assert.ok(!groqRequests[0].url.includes("workers.dev"), "no workers.dev in the outbound path");
    const sent = JSON.parse(groqRequests[0].body);
    assert.equal(sent.model, "openai/gpt-oss-120b");
    assert.equal(sent.temperature, 0.25);
    assert.equal(sent.top_p, 0.9);
    assert.equal(sent.max_tokens, 2048);
    assert.equal(sent.reasoning_effort, "low", "a reasoning model must not spend the whole budget thinking");
    assert.equal(sent.messages[0].role, "system", "the clinical constitution leads");
  });

  await check("PR-016: the secret travels as a bearer header and appears in no response body", async () => {
    assert.equal(groqRequests[0].headers.get("authorization"), `Bearer ${GROQ_FAKE_KEY}`);
    const health = await groqMf.dispatchFetch(url("/health")).then((r) => r.json());
    assert.equal(health.upstream.groq.configured, true);
    assert.equal(health.upstream.groq.model, "openai/gpt-oss-120b");
    assert.equal(health.upstream.workers_ai.model, "@cf/meta/llama-3.3-70b-instruct");
    const text = JSON.stringify(health);
    assert.ok(!text.includes(GROQ_FAKE_KEY), "/health must not leak the secret");
    assert.ok(!text.includes("api.groq.com/openai"), "/health names the upstream, not the endpoint");
  });

  await groqMf.dispose();

  await mf.dispose();
  try { unlinkSync(new URL(HARNESS_FILE, import.meta.url)); } catch { /* already gone */ }

  function headingMissing(n) { return `missing section ${n + 1}`; }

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
