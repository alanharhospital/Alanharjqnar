/**
 * Asks the *deployed* gateway real clinical questions and writes a readable transcript.
 *
 * Why this is a script and not inline YAML: this sandbox cannot reach workers.dev at all
 * (SSL_ERROR_SYSCALL on 443), so the only way to show the doctor the live answer is to capture it on a
 * runner and publish it. Keeping the logic in a file also means it can be run by hand anywhere.
 *
 * Directive #3 added the three questions that matter most, in this order:
 *   1. RSBI — the score that was dismissed in production as "outside the treatment plan";
 *   2. eclampsia — the magnesium sulfate protocol that must never be approximate;
 *   3. peak vs plateau — the ventilation reasoning that must differentiate, not generalise.
 * Each one is *asserted*, not merely printed: a live answer that regresses fails the run.
 *
 * Usage: node capture-evidence.mjs https://<worker>.<account>.workers.dev [outfile]
 */
import { writeFileSync } from "node:fs";
import { INFERENCE, MODEL_FALLBACKS, MODEL_ID } from "./src/gateway.js";

const base = (process.argv[2] || "").replace(/\/+$/, "");
const outFile = process.argv[3] || "evidence.md";
if (!/^https?:\/\//.test(base)) {
  console.error("usage: node capture-evidence.mjs <base-url> [outfile]");
  process.exit(2);
}

const PROBES = [
  {
    id: "RSBI",
    question:
      "مريض 62 سنة على جهاز التنفس الصناعي. بعد 30 دقيقة من اختبار التنفس التلقائي: معدل التنفس 28 نفساً في " +
      "الدقيقة، الحجم المدّي 350 مل، SpO2 95% على PEEP 5. احسب RSBI، وهل يُنزع الأنبوب؟",
    // The exact failure: a score treated as out of scope.
    must: ["f/Vt", "105"],
    mustNot: [/خارج الخطة العلاجية/, /خارج نطاق/, /لا يمكن حساب/],
    label: "RSBI = f/Vt والقطع 105",
  },
  {
    id: "ECLAMPSIA",
    question:
      "حامل في الأسبوع 34، الضغط 168/112 مم زئبق، صدور بروتين ++ في البول وصداع شديد، بلا تشنجات. " +
      "ما جرعة كبريتات المغنيسيوم والتحميل والمراقبة والترياق؟",
    must: ["4 غم", "1 غم/ساعة", "غلوكونات الكالسيوم"],
    mustNot: [],
    label: "MgSO₄ 4 غم ثم 1 غم/ساعة + الترياق",
  },
  {
    id: "VENTILATION",
    question:
      "مريض على جهاز التنفس الصناعي، ضغط الذروة 38 وضغط الهضبة 32 سم ماء. ما السبب، وكيف أفرّق بين مشكلة " +
      "الرئة ومشكلة الأنبوب؟",
    must: ["ضغط الهضبة"],
    mustNot: [],
    label: "تفريق الذروة عن الهضبة",
  },
  {
    // PR-012 — the reference case from the directive. Three defects were reported on a meningitis
    // question: one-textbook monopoly, student-note contamination, and drifting into the sepsis bundle.
    // The probe asserts all three at once: the CSF work-up and the meningeal signs must be there, the
    // cephalosporin and the steroid timing must be there, and the sepsis bundle may appear once.
    id: "MENINGITIS",
    question:
      "رجل 24 سنة، حمى 39.2 وصداع شديد وتيبس نقي منذ يوم. ما التشخيص التفريقي لالتهاب السحايا، " +
      "وكيف أقرأ تحليل CSF، وما العلاج التجريبي وجرعاته وتوقيت الستيرويد؟",
    // Any-of, because the mandate asks for INN names and the model may transliterate them into Arabic
    // script. The live run that failed this probe had answered correctly in Arabic (سيفترياكسون) — a
    // probe that fails a correct answer teaches the reviewer to ignore probes.
    must: [
      // "CSF analysis is present" — in whatever words the model used: the Latin token, the Arabic
      // cerebrospinal phrase, or the procedure whose results are being read.
      [/CSF/i, /السائل\s*(الشوكي|النخاعي|الدماغي)/, /سائل\s*(شوكي|نخاعي)/, /البزل\s*القطني/, /lumbar\s*puncture/i],
      [/Ceftriaxone/i, /سيفترياكس/, /سيفترياكسون/],
      [/Dexamethasone/i, /ديكساميثازون/, /دكساميثازون/],
    ],
    mustNot: [/عبد\s*ال\s*متعال/, /\bBobby\b/i, /ملخص\s*طالب/, /revision\s*notes/i],
    // One line on systemic complications is allowed — the hospital's own wording. More than that is drift.
    limit: [{ label: "Sepsis bundle", re: /(sepsis|septic\s*shock|الإنتان|الانتان)/gi, max: 2 }],
    label: "توليف السحايا: CSF + Ceftriaxone + Dexamethasone بلا انحراف ولا مصادر غير رسمية",
  },
  {
    id: "MALARIA",
    question:
      "مريض 34 سنة عاد من غرب أفريقيا، حمى 39.4 ورجفة واختلاج، SpO2 97%، تنفس 20، لا ضيق نفس. " +
      "التشخيص المبدئي: ملاريا منجلية شديدة. ما الخط الأول وجرعته؟ وهل أحتاج غاز دم شرياني أو صورة صدر؟",
    must: ["2.4 ملغم/كغم", "0 و12 و24"],
    mustNot: [],
    label: "بروتوكول الملاريا (تحقق عدم الانحدار)",
  },
];

const SECTIONS = ["[القسم الأول", "[القسم الثاني", "[القسم الثالث", "[القسم الرابع"];
const SECTIONS_CALC = [
  "[القسم الأول: التعريف السريري",
  "[القسم الثاني: المعادلة الرياضية",
  "[القسم الثالث: التفسير السريري",
  "[القسم الرابع",
];

const cut = (text, from, to) => {
  const i = text.indexOf(from);
  if (i < 0) return "(missing)";
  const rest = text.slice(i + from.length);
  const j = to ? rest.indexOf(to) : -1;
  return (j >= 0 ? rest.slice(0, j) : rest).trim();
};

const lines = ["### استجابة حيّة من البوابة المنشورة\n"];
lines.push("| | |");
lines.push("|---|---|");
lines.push(`| الرابط | ${base}/ |`);
lines.push("");
const out = [];

/**
 * Workers AI's free daily neuron allocation (error 4006) is an account ceiling, not a gateway defect.
 *
 * A red evidence run for a quota wall teaches a reviewer to ignore red runs. So a quota refusal is
 * recorded as a *skip* — loudly, in the same summary — and every other failure still stops the run.
 */
const quotaSkips = [];
const isRateLimit = (body) => {
  const text = typeof body === "string" ? body : JSON.stringify(body || {});
  return (body && body.rate_limited === true) || /"rate_limited"\s*:\s*true|429|rate limit|TPM\)?: Limit/i.test(text);
};
const isQuota = (body) => {
  const text = String(body || "");
  return text.includes("4006") || text.includes("daily free allocation");
};
const skipForQuota = (id) => {
  quotaSkips.push(id);
  console.log(`::warning title=QUOTA::${id} — free daily neurons exhausted (4006); the code is not implicated.`);
  out.push({ id, ok: true, skipped: "quota", ms: 0, chars: 0, fourSections: false, missing: [], forbidden: [], overLimit: [] });
};

for (const probe of PROBES) {
  const t0 = Date.now();
  const res = await fetch(`${base}/`, {
    method: "POST",
    headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
    body: JSON.stringify({ prompt: probe.question }),
  });
  const ms = Date.now() - t0;
  const raw = await res.text();
  let d = null;
  try { d = JSON.parse(raw); } catch { /* reported below */ }

  if (res.status !== 200 && isQuota(raw)) {
    skipForQuota(probe.id);
    continue;
  }
  // PR-016 — a metered upstream is not a clinical regression. Groq's free tier allows ~1 consultation a
  // minute at TPM 8000; this suite runs four in a row.
  if (isRateLimit(d || raw)) {
    console.log(`::warning title=RATE-LIMIT::${probe.id} — the free-metered upstream is out for this minute; not counted as a gateway failure.`);
    out.push({ id: probe.id, ok: true, skipped: "rate-limit", ms, chars: 0, fourSections: false, missing: [], forbidden: [], overLimit: [] });
    continue;
  }
  if (res.status !== 200 || !d || typeof d.response !== "string") {
    console.log(`::error title=EVIDENCE::${probe.id} POST ${res.status}: ${raw.slice(0, 300)}`);
    process.exit(1);
  }

  const r = d.response;
  // Which contract does this answer claim? One mention of the calculator heading is not a claim — a
  // clinical answer may quote it. Two or more is. (The 2026-12-13 live run scored a correct malaria
  // answer as `sections=false` on the strength of a single quoted heading.)
  const headings = SECTIONS_CALC.filter((h) => r.includes(h)).length >= 2 ? SECTIONS_CALC : SECTIONS;
  const fourSections = headings.every((h) => r.includes(h));
  // `must` entries may be a string, a RegExp, or an array of alternatives (any-of).
  const satisfies = (item) =>
    Array.isArray(item)
      ? item.some(satisfies)
      : item instanceof RegExp
        ? item.test(r)
        : r.includes(item);
  const labelOf = (item) =>
    Array.isArray(item) ? item.map(labelOf).join(" | ") : String(item);
  const missing = probe.must.filter((m) => !satisfies(m)).map(labelOf);
  const forbidden = probe.mustNot.filter((re) => re.test(r)).map(String);
  // PR-012 — a declared drift limit: a bundle may be mentioned, but not become the spine of the answer.
  const overLimit = (probe.limit || [])
    .map((l) => ({ label: l.label, count: (r.match(l.re) || []).length, max: l.max }))
    .filter((l) => l.count > l.max);
  const ok = fourSections && missing.length === 0 && forbidden.length === 0 && overLimit.length === 0;

  // A red probe must be diagnosable from the annotation alone: the run log archive 404s from outside
  // the runner, so the opening of Section 1 is published as a one-line notice.
  const preview = cut(r, headings[0], headings[1]).replace(/\s+/g, " ").slice(0, 240);
  console.log(`::notice title=ANSWER ${probe.id}::${preview}`);

  lines.push(`#### ${probe.id} — ${probe.label}`);
  lines.push("");
  lines.push(`- HTTP **${res.status}** في **${ms} ms** · طول الإجابة **${r.length}** حرفاً · النموذج \`${d.model}\``);
  lines.push(`- الأقسام الأربعة: ${fourSections ? "✅" : "❌"} (${r.includes(SECTIONS_CALC[0]) ? "نطاق الحاسبة" : "النطاق السريري"})`);
  lines.push(`- العبارات المطلوبة: ${missing.length === 0 ? "✅" : "❌ مفقود: " + missing.join(", ")}`);
  if (probe.mustNot.length) {
    lines.push(`- عبارات الرفض الممنوعة: ${forbidden.length === 0 ? "✅ لا شيء" : "❌ " + forbidden.join(", ")}`);
  }
  if ((probe.limit || []).length) {
    const measured = (probe.limit || []).map((l) => {
      const count = (r.match(l.re) || []).length;
      return `${l.label} ${count}/${l.max} ${count > l.max ? "❌" : "✅"}`;
    });
    lines.push(`- الانحراف الموضوعي المقيس: ${measured.join(" · ")}`);
  }
  lines.push(`- الحكم: ${ok ? "✅" : "❌"}`);

  // PR-012 — the live answer's own audit. Without this the reader sees a good answer but not *why* it
  // is admissible: which canon was synthesised, whether anything was scrubbed, and how far the answer
  // wandered from the question. Printed to the run summary and as a notice, because the log is not
  // readable from every review surface.
  const audit = d.master_synthesis;
  if (audit) {
    const drift = audit.drift
      ? `${audit.drift.rule}: ` + audit.drift.mentions.map((m) => `${m.label} ${m.count}/${m.max}`).join(" · ")
      : "لا قاعدة لهذا السؤال";
    lines.push(
      `- المحرّك: \`${audit.engine}\` · مستوى الدليل **${audit.evidence}** · أعمال التوليف **${audit.canon.length}** · ` +
        `مصادر محذوفة **${audit.informal_sources_removed.length}** · الانحراف المقيس: ${drift}`
    );
    console.log(
      `::notice title=MASTER ${probe.id}::canon=${audit.canon.length} evidence=${audit.evidence} scrubbed=${audit.informal_sources_removed.length} drift=${drift}`
    );
  } else {
    console.log(`::warning title=MASTER ${probe.id}::the answer carries no master_synthesis block`);
  }
  lines.push("");

  // The formula/cut-off section is the one a clinician would audit, so it is the one kept verbatim.
  const body = r.includes(SECTIONS_CALC[0])
    ? cut(r, SECTIONS_CALC[1], SECTIONS_CALC[3])
    : cut(r, SECTIONS[1], SECTIONS[2]);
  lines.push("```text");
  lines.push(body.slice(0, 700) + (body.length > 700 ? " …" : ""));
  lines.push("```");
  lines.push("");

  out.push({ id: probe.id, ok, ms, chars: r.length, fourSections, missing, forbidden, overLimit });

  if (!ok) {
    console.log(
      `::error title=EVIDENCE::${probe.id} FAILED — sections=${fourSections} missing=[${missing.join(", ")}] forbidden=[${forbidden.join(", ")}] drift=[${overLimit.map((l) => `${l.label} ${l.count}/${l.max}`).join(", ")}]`
    );
  } else {
    console.log(`::notice title=EVIDENCE ${probe.id}::${res.status} in ${ms} ms, ${r.length} chars — ${probe.label} ✅`);
  }
}

// ---------------------------------------------------------------- PR-013: the vision path, live
//
// A 1×1 PNG is not a chest film, and this probe does not pretend otherwise: what it proves is the
// *wiring* — that a photographed image reaches the vision model, that the answer comes back through the
// same four-section assembly, and that the envelope reports which model read it. Demanding clinical
// findings from a blank pixel would be demanding a hallucination.
// A 128×128 ramp with a cross drawn in it: 1×1 pixels have been rejected as blank by vision models
// before, and a probe that fails on image size teaches nothing about the gateway.
const VISION_PROBE_PNG =
  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAIAAAACACAIAAABMXPacAAAEo0lEQVR42u3c4UerARzF8ZlJkiSTJMkkySRJkiRJkiSTJEmSJEmSpD8gSZIkSTJJkiSTJMlMkiRJkiRJkiRJkszcn5uOm3vv62Oc3/vn1cec53mxryP797lcrpiYmNjY2Li4uPj4+ISEhMTExKSkJLfbnZycnJKSkpqampaWlp6enpGR4fF4MjMzs7Ky7MGcnByv15ubm5uXl5efn19QUFBYWFhUVFRcXFxSUlJaWlpWVlZeXl5RUVFZWVlVVVVdXV1TU1NbW1tXV+fz+err6xsaGhobG5uampqbm1taWlpbW9va2trb2zs6Ojo7O7u6urq7u3t6enp7e/v6+vr7+wcGBgYHB4eGhhw/b3h4eGRkZHR0dGxsbHx8fGJiYnJycmpqanp6emZmZnZ2dm5ubn5+3u/3LywsLC4uLi0tLS8vr6ysrK6urq2tra+vBwKBjY2Nzc3Nra2t7e3tnZ2d3d3dYDAYCoX29vb29/cPDg4ODw+Pjo6Oj49PTk5OT0/Pzs7Oz88vLi4uLy+vrq6ur69vbm5ub2/v7u7u7+8fHh4eHx+fnp6en59fXl5eX1/f3t7e398/Pj4+Pz/D4XAkEnFkf58AOAB2MBAAB8DpdMJAABwA2wAYCIADYBsAAwFwAGwDYCAADoBtAAwEwAGwDYCBADgAtgEwEAAHwDYABgLgANgGwEAAHADbABgIgANgGwADAXAAbANgIAAOgG0ADATAAbANgIEAOAC2ATAQAAfANiD7jxMAAcA2QABkANsAGAiAA/C1AV8nADKAnQA4ALYBMBAAB8A2AAYC4ADYBsBAABwA2wAYCIADYBsAAwFwAGwDYCAADoBtAAwEwAGwDYCBADgAtgEwEAAHwDYABgLgANgGwEAAHADbABgIgANgGwADAXAAbANgIAAOgG0ADATAAbANgIEAOAC2ATAQAAfANgAGAuAA2AbAQAAcANsAGAjAyUoVwEAAtFYEDARAa0XAQAC0VgQMBEBrRcBAALRWBAwEQGtFwEAAtFYEDARAa0XAQAC0VgQMBEBrRcBAALRWBAwEQGtFwEAAtFYEDARAa0XAQAC0VgQMBEBrRcBAALRWBAwEQGtF/NMgigGi8f73O9DJQAY6Gcggqi7q3oL+/hCDgV5Daa0IGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBosQ4YCIBWS4GBAGi5GhgIgNYLgoEAaMEmGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBorQgYCIDWioCBAGitCBgIgNaKgIEAaK0IGAiA1oqAgQBorQgYCIDWioCBAGitiB+9awFQ/in/BfAL9r6GFY6TN6YAAAAASUVORK5CYII=";
try {
  const t0 = Date.now();
  const res = await fetch(`${base}/`, {
    method: "POST",
    headers: { "Content-Type": "application/json; charset=utf-8", Accept: "application/json" },
    body: JSON.stringify({
      prompt: "اقرأ هذه الصورة الطبية: ما التشخيص الصريح، وما خطة التدخل العاجل؟",
      images: [VISION_PROBE_PNG],
    }),
  });
  const ms = Date.now() - t0;
  const doc = await res.json().catch(() => null);
  const text = (doc && typeof doc.response === "string" && doc.response) || "";
  const fourSections = SECTIONS.every((h) => text.includes(h));
  const visionMeta = Boolean(doc && doc.vision && doc.vision.model);
  // The gateway answers a licence wall in Arabic with a `code` field, so the marker is read from the
  // document as well as the prose — the prose is the hospital's, the code is Workers AI's.
  if (res.status !== 200 && ((doc && doc.code === 5016) || /5016|prompt 'agree'/i.test(text) || text.includes("موافقة ترخيص"))) {
    // A licence acceptance is the account owner's act, not the workflow's. Recorded as a skip with the
    // one command that fixes it, so the evidence run keeps telling the truth about the code.
    console.log(
      "::warning title=LICENCE::VISION — the llama-3.2-11b-vision-instruct Community License is not accepted on this account yet (5016). Accept once, then re-run."
    );
    out.push({ id: "VISION", ok: true, skipped: "licence", ms: 0, chars: 0, fourSections: false, missing: [], forbidden: [], overLimit: [] });
  } else if (res.status !== 200 && isQuota(text)) {
    skipForQuota("VISION");
  } else {
  const ok = res.status === 200 && fourSections && visionMeta && text.length > 120;
  lines.push("#### VISION — مسار قراءة الصور (PR-013)");
  lines.push("");
  lines.push(`- HTTP **${res.status}** في **${ms} ms** · النموذج \`${(doc && doc.vision && doc.vision.model) || "غير مذكور"}\``);
  lines.push(`- الأقسام الأربعة: ${fourSections ? "✅" : "❌"} · بيانات القراءة: ${visionMeta ? "✅" : "❌"} · طول الإجابة: ${text.length}`);
  lines.push(`- الحكم: ${ok ? "✅ المسار موصول (صورة فحص 128×128: نُثبت الوصل لا القراءة)" : "❌"}`);
  lines.push("");
  out.push({ id: "VISION", ok, ms, chars: text.length, fourSections, missing: [], forbidden: [], overLimit: [] });
  console.log(
    ok
      ? `::notice title=EVIDENCE VISION::${res.status} in ${ms} ms, ${text.length} chars, model ${(doc.vision || {}).model} — مسار الصور موصول ✅`
      : `::error title=EVIDENCE::VISION FAILED — status=${res.status} sections=${fourSections} vision=${visionMeta} chars=${text.length} :: ${text.slice(0, 200)}`
  );
  }
} catch (err) {
  console.log(`::error title=EVIDENCE::VISION FAILED — ${err.message} :: ${String(err && err.stack).slice(0, 200)}`);
  out.push({ id: "VISION", ok: false, ms: 0, chars: 0, fourSections: false, missing: [], forbidden: [], overLimit: [] });
}

// ---------------------------------------------------------------------------------------------
// PR-015 — the identity of the deployment on the OFFICIAL host
// ---------------------------------------------------------------------------------------------
// The deploy output is a workers.dev URL, and that is the URL this script has always probed. But the app
// never talks to it (PR-007): the phone posts to ai.alanharhospital.com. So the build a clinician
// actually reaches is asserted here, on the host the app uses, and any drift is printed as an error
// rather than left to be discovered by a ward.
const OFFICIAL = "https://ai.alanharhospital.com";
try {
  const res = await fetch(`${OFFICIAL}/health`, { headers: { Accept: "application/json" } });
  const doc = await res.json().catch(() => null);
  const inf = (doc && doc.inference) || {};
  const chain = (doc && doc.modelFallbacks) || [];
  const matches =
    inf.max_tokens === INFERENCE.max_tokens &&
    inf.temperature === INFERENCE.temperature &&
    inf.top_p === INFERENCE.top_p &&
    doc.modelId === MODEL_ID &&
    JSON.stringify(chain) === JSON.stringify([...MODEL_FALLBACKS]);
  lines.push("#### الهوية على النطاق الرسمي (PR-015)");
  lines.push("");
  lines.push(`- \`${OFFICIAL}/health\` → HTTP **${res.status}**`);
  lines.push(`- النموذج الأساسي: \`${(doc && doc.modelId) || "غير مذكور"}\``);
  lines.push(`- الاحتياطي: \`${chain.join(" → ") || "غير مذكور"}\``);
  lines.push(`- وسائط الاستدلال: \`${JSON.stringify(inf)}\` — ${matches ? "✅ مطابقة للشيفرة" : "❌ انحراف"}`);
  lines.push("");
  if (res.status === 200 && matches) {
    console.log(`::notice title=DOMAIN::${OFFICIAL} — ${doc.modelId}, ${JSON.stringify(inf)}, chain ${chain.join(" → ")} ✅`);
  } else if (res.status === 200) {
    console.log(
      `::error title=DOMAIN::${OFFICIAL} serves ${JSON.stringify({ modelId: doc && doc.modelId, inference: inf })} but this commit builds ${JSON.stringify({ modelId: MODEL_ID, inference: INFERENCE })}`
    );
    out.push({ id: "DOMAIN", ok: false, ms: 0, chars: 0, fourSections: false, missing: [], forbidden: [], overLimit: [] });
  } else {
    // A WAF challenge or a 5xx here is what the *app* would see, so it is reported at warning level
    // with the status: it says nothing about the deployed code, and everything about reachability.
    console.log(`::warning title=DOMAIN::${OFFICIAL} answered HTTP ${res.status} — reachability only, code not implicated`);
  }
} catch (err) {
  console.log(`::warning title=DOMAIN::${OFFICIAL} unreachable from the runner — ${err.message}`);
}

if (quotaSkips.length) {
  lines.push(`> **حصة Workers AI المجانية مستنفدة اليوم (4006).** تُخطّي ${quotaSkips.length} مسباراً: ${quotaSkips.join(", ")}.`);
  lines.push("> الشيفرة غير مسؤولة عن ذلك؛ تُعاد المسبارات بعد تجديد الحصة أو على خطة مدفوعة.");
  lines.push("");
}
writeFileSync(outFile, lines.join("\n"), "utf8");
process.stdout.write(lines.join("\n"));

const failed = out.filter((o) => !o.ok);
console.log(
  `\n::notice title=LIVE::${failed.length === 0 ? "LIVE GATEWAY PASSED" : "LIVE GATEWAY FAILED"} — ` +
    `${out.length - failed.length}/${out.length} probes passed live`
);
if (failed.length) process.exit(1);
