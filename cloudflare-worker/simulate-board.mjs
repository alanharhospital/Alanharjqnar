#!/usr/bin/env node
/**
 * PR-015 — an offline rehearsal of a board-grade consultation.
 *
 * ## What this proves, and what it does not
 *
 * It proves the *assembly*: that a 70B-style answer written with clinical justifications reaches the
 * clinician with its reasons intact, inside the four contracted quadrants, with the fourth quadrant
 * built from the reference canon rather than from the model's imagination — and that the mandate the
 * model receives actually contains the eloquence protocol and still contains every PR-012 invariant.
 *
 * It does **not** prove that the model writes like this. That is a measurement, and it needs a live
 * neuron budget; the deploy workflow's evidence step is where it happens. Claiming otherwise here
 * would be the same mistake as a green badge on an unreachable gateway.
 *
 * Usage:  node simulate-board.mjs
 */

import {
  INFERENCE,
  MODEL_FALLBACKS,
  MODEL_ID,
  SECTIONS,
  SYSTEM_PROMPT,
  assembleAnswer,
  referencesFor,
} from "./src/gateway.js";

const CASES = [
  {
    id: "MENINGITIS",
    question: "رجل 24 سنة، حمى 39.2، صداع شديد، تيبس نقفي، هل هذا التهاب سحايا جرثومي؟ وما الخطة؟",
    answer: [
      SECTIONS.one,
      "🩺 **التقييم:** التثلث الكلاسيكي (حمى + صداع + تيبس نقفي) يرفع الاحتمال قبل الزرع إلى ~80%.",
      "",
      "| الاحتمال | ما يدعمه | ما ينفيه | المعطى الذي سيغيّر الترتيب |",
      "|---|---|---|---|",
      "| التهاب سحايا جرثومي | تيبس نقفي، حمى عالية، عمر شاب | غياب رعاف أو بؤرة | نتيجة CSF (WBC > 1000، Neutrophils > 80%) |",
      "| التهاب سحايا فيروسي | بادرة فيروسية، سكر طبيعي | حمى 39.2 وتيبس صريح | PCR في CSF |",
      "",
      SECTIONS.two,
      "💊 تم تفضيل **Ceftriaxone (سيفترياكسون) 2 g IV q12h** لقدرته الفائقة على النفوذ عبر الحاجز الدموي",
      "الدماغي والوصول إلى تراكيز قاتلة للجراثيم في السائل الشوكي، مع **Vancomycin (فانكومايسين)",
      "15–20 mg/kg IV q8–12h** لتغطية المكورات الرئوية المقاومة، و**Dexamethasone 10 mg IV q6h** قبل أو",
      "مع أول جرعة لأنه يقلل الالتهاب السحائي والوفيات في المكورات الرئوية.",
      "",
      SECTIONS.three,
      "⚠️ **محاذير حرجة:** تأخير المضاد لأجل الطبقي ممنوع؛ البزل القطني ممنوع مع علامات بؤرية أو وذمة",
      "حليمة؛ مراقبة Trough للفانكومايسين ووظائف الكلى.",
    ].join("\n"),
  },
  {
    id: "DKA",
    question: "شاب 19 سنة، سكر 480، pH 7.09، بيكربونات 9، كيتونات ++، تنفس كوسماول. ما الخطة والجرعات؟",
    answer: [
      SECTIONS.one,
      "🩺 **التقييم:** pH 7.09 مع بيكربونات 9 وتنفس كوسماول = حماض كيتوني سكري شديد (Severe DKA).",
      "الفجوة الأنيونية مرتفعة، والسبب هو نقص الإنسولين مع زيادة الأجسام الكيتونية.",
      "",
      SECTIONS.two,
      "💊 **الإنسولين:** تسريب وريدي مستمر 0.1 وحدة/كغم/ساعة بعد ساعة من محلول ملحي 0.9% — ولماذا؟ لأن",
      "الإنسولين يوقف تحلل الشحوم في الكبد ويطفئ إنتاج الكيتون، والتسريب المستمر يمنع الهبوط المفاجئ",
      "للبوتاسيوم. البوتاسيوم يُضاف فقط إذا كان < 5.2 mEq/L. البيكربونات لا تُعطى إلا عند pH < 6.9.",
      "",
      SECTIONS.three,
      "⚠️ أخطر خطأين: إنسولين قبل الإنعاش الوريدي، وإغفال البوتاسيوم — كلاهما يقتل عبر اضطراب النظم.",
    ].join("\n"),
  },
];

const failures = [];
const check = (name, cond, detail = "") => {
  if (!cond) failures.push(`${name} ${detail}`);
};

console.log(`PR-015 board rehearsal — model ${MODEL_ID}`);
console.log(`chain: ${[MODEL_ID, ...MODEL_FALLBACKS].join(" → ")}`);
console.log(`inference: ${JSON.stringify(INFERENCE)}\n`);

// The mandate itself: the eloquence protocol must be present, and the PR-012 invariants with it.
check("mandate.eloquence", SYSTEM_PROMPT.includes("بروتوكول البلاغة والوقار السريري"));
check("mandate.justification", SYSTEM_PROMPT.includes("التعليل السريري الأكاديمي"));
check("mandate.pr012.zero.informal", SYSTEM_PROMPT.includes("Zero Informal Source Rule"));
check("mandate.pr012.synthesis", SYSTEM_PROMPT.includes("Mandatory Multi-Textbook Synthesis"));
check("mandate.pr012.quadrants", SYSTEM_PROMPT.includes("العقد السريري الرباعي"));
check("mandate.library.icon.reserved", SYSTEM_PROMPT.includes("📚 محجوز للربع الرابع"));

for (const testCase of CASES) {
  const assembled = assembleAnswer(testCase.answer, testCase.question, false, []);
  const sections = [
    SECTIONS.one,
    SECTIONS.two,
    SECTIONS.three,
    SECTIONS.four,
  ];
  const missing = sections.filter((heading) => !assembled.includes(heading));
  check(`${testCase.id}.four.quadrants`, missing.length === 0, missing.join(" | "));

  // The reason a consultant is a consultant: the justification survives assembly untouched.
  const justified = /لأن|لقدرته|لماذا/.test(assembled);
  check(`${testCase.id}.clinical.justification.kept`, justified);
  check(`${testCase.id}.latin.inn.in.parentheses`, /\([A-Z][a-zA-Z]+\)/.test(assembled));
  check(`${testCase.id}.icons.present`, /🩺|💊|⚠️/.test(assembled));

  // Section 4 is the server's, built from the canon — never the model's.
  const refs = referencesFor(testCase.question);
  check(`${testCase.id}.refs.from.canon`, refs.length > 0);
  const firstRef = refs[0]?.url || "";
  check(`${testCase.id}.refs.url.trusted`, /^https:\/\/(pubmed|www\.)?[a-z.]*(nih\.gov|who\.int|sccm\.org|diabetesjournals\.org|kdigo\.org|idsociety\.org|ahajournals\.org)/.test(firstRef), firstRef);

  // A rendered excerpt, so a human can read what the patient's doctor would read.
  console.log(`\n──────────── ${testCase.id} ────────────`);
  console.log(assembled.slice(0, 900));
  console.log(`… [${assembled.length} chars total, 4 quadrants, ${refs.length} canonical references]`);
}

console.log();
if (failures.length === 0) {
  console.log("BOARD REHEARSAL PASSED — assembly, justifications, quadrants and canon intact");
} else {
  failures.forEach((f) => console.log(`FAIL ${f}`));
  console.log(`BOARD REHEARSAL FAILED (${failures.length})`);
  process.exit(1);
}
