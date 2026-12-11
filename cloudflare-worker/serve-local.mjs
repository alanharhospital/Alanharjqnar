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
 * `env.AI` is a stand-in (there is no Workers AI without an account): it returns a fixed but realistic
 * Section-2 body, so every byte *around* it — the hospital protocol, the doses, the references, the
 * envelope — is produced by the real code path. What is proven here is the gateway; what is not proven
 * is the model's wording, which only a deployment can show.
 */

// Loaded dynamically so a missing dev dependency reads as an instruction, not a module resolver trace.
const { Miniflare } = await import("miniflare").catch(() => {
  console.error('This harness needs miniflare:  cd cloudflare-worker && npm install');
  process.exit(2);
});
import { writeFileSync, unlinkSync } from "node:fs";

const port = Number(process.argv[2]) || 8787;

const HARNESS = `
import worker from "./worker.js";

const BODY =
  "**التقييم التكاملي:** صورة سريرية متوافقة مع الملاريا المنجلية الشديدة بعد عودة من منطقة موبئة.\\n\\n" +
  "1. **الملاريا المنجلية الشديدة** — يدعمها الحمى 39.4 والاختلاج والعودة من غرب أفريقيا؛ ينفيها غياب المسحة (لم تُطلب بعد).\\n" +
  "2. **الإنتان البكتيري المصاحب** — يدعمه الاختلاج والتسارع؛ ينفيه غياب بؤرة واضحة وSpO2 97%.\\n" +
  "3. **الحمى النزفية الفيروسية** — يدعمها السفر؛ ينفيها غياب النزف وغياب الصفيحات المنخفضة (لم تُطلب بعد).\\n\\n" +
  "**المعطى الواحد الذي سيغيّر الترتيب:** نتيجة المسحة الكثيفة وكثافة الطفيليات؛ كثافة أعلى من 5% ترفع الحالة إلى رعاية مركزة فورية.\\n\\n" +
  "**الخطة التشخيصية:** مسحة كثيفة ورقيقة بصبغة جيمزا مع RDT فوراً (تُكرَّر كل 8–12 ساعة حتى ثلاث مرات عند السلبية)، تعداد دم، سكر الدم، لاكتات، كرياتينين، بيليروبين، وتخثر.\\n\\n" +
  "**الخطة العلاجية:** يُبدأ الأرتيسونات الوريدي فوراً حسب بروتوكول القسم الأول دون انتظار نتيجة المسحة، مع مراقبة سكر الدم كل 4 ساعات (نقص السكر شائع في الملاريا الدماغية) وتجنب فرط تحميل السوائل.\\n\\n" +
  "**ما لا يُفعل:** لا يُعطى الكلوروكين في المرض الشديد، ولا تُبدأ المضادات الحيوية واسعة الطيف بلا دليل بؤري إلا إذا بقي التشخيص الإنتاني قائماً بعد المسحة.";

export default {
  async fetch(request, env, ctx) {
    return worker.fetch(request, {
      ...env,
      AI: { async run() { return { response: BODY, usage: { prompt_tokens: 1024, completion_tokens: 430 } }; } },
    }, ctx);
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
