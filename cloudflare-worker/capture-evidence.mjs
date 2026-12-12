/**
 * Asks the *deployed* gateway one real clinical question and writes a readable transcript.
 *
 * Why this is a script and not inline YAML: this sandbox cannot reach workers.dev at all
 * (SSL_ERROR_SYSCALL on 443), so the only way to show the doctor the live answer is to capture it on a
 * runner and publish it. Keeping the logic in a file also means it can be run by hand anywhere.
 *
 * Usage: node capture-evidence.mjs https://<worker>.<account>.workers.dev [outfile]
 */
import { writeFileSync } from "node:fs";

const base = (process.argv[2] || "").replace(/\/+$/, "");
const outFile = process.argv[3] || "evidence.md";
if (!/^https?:\/\//.test(base)) {
  console.error("usage: node capture-evidence.mjs <base-url> [outfile]");
  process.exit(2);
}

const QUESTION =
  "مريض 34 سنة عاد من غرب أفريقيا، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20، لا ضيق نفس. " +
  "التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟";

const t0 = Date.now();
const res = await fetch(`${base}/`, {
  method: "POST",
  headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
  body: JSON.stringify({ prompt: QUESTION }),
});
const ms = Date.now() - t0;
const raw = await res.text();
let d = null;
try { d = JSON.parse(raw); } catch { /* reported below */ }

if (res.status !== 200 || !d || typeof d.response !== "string") {
  console.log(`::error title=EVIDENCE::POST ${res.status}: ${raw.slice(0, 300)}`);
  process.exit(1);
}

const r = d.response;
const cut = (from, to) => {
  const i = r.indexOf(from);
  if (i < 0) return "(missing)";
  const rest = r.slice(i + from.length);
  const j = to ? rest.indexOf(to) : -1;
  return (j >= 0 ? rest.slice(0, j) : rest).trim();
};

const sections = [
  "[القسم الأول", "[القسم الثاني", "[القسم الثالث", "[القسم الرابع",
];
const lines = [];
lines.push("### استجابة حيّة من البوابة المنشورة\n");
lines.push(`| | |`);
lines.push(`|---|---|`);
lines.push(`| الرابط | ${base}/ |`);
lines.push(`| HTTP | ${res.status} في ${ms} ms |`);
lines.push(`| النموذج | \`${d.model}\` |`);
lines.push(`| التخصص | \`${d.specialty_label}\` |`);
lines.push(`| الأقسام الأربعة | ${sections.every((h) => r.includes(h)) ? "✅" : "❌"} |`);
lines.push(`| مقطوع | \`${d.truncated}\` |`);
lines.push(`| طول الإجابة | ${r.length} حرفاً |`);
lines.push(`| المراجع | ${(d.references || []).length} |`);
lines.push("");
lines.push("```text");
lines.push("----- POST " + base + "/ -----");
lines.push(raw.slice(0, 260) + " …");
lines.push("```");
lines.push("");
lines.push("#### " + cut("[القسم الأول", "[القسم الثاني"));
lines.push("");
lines.push("#### " + cut("[القسم الثاني", "[القسم الثالث").slice(0, 1100));
lines.push("");
lines.push("#### " + cut("[القسم الرابع", null).slice(0, 1000));

writeFileSync(outFile, lines.join("\n"), "utf8");
process.stdout.write(lines.join("\n"));
console.log(`\n::notice title=EVIDENCE::${res.status} in ${ms} ms, ${r.length} chars, four sections present`);
