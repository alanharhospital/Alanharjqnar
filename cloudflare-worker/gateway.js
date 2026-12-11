/**
 * Al-Anhar Clinical Gateway — request handling, clinical mandate, and response contract.
 *
 * This module is deliberately **pure**: it turns a Request into a Response and takes the AI runner as a
 * parameter. Nothing here touches `env.AI` directly. That is what makes the clinical mandate testable
 * on any machine (`verify-local.mjs`, no network, no Cloudflare account), and it is also why the
 * Worker entry (`worker.js`) is eight lines long.
 *
 * ## Why Section 1 is assembled here and not by the model
 *
 * The hospital's own protocol is the one part of an answer that must never be paraphraseable. If the
 * model writes Section 1, then a hallucinated dose is labelled "hospital protocol"; if the server
 * writes it, the dose is a constant in source and the model can only discuss it. Same for the
 * references in Section 3: a link is either generated from a template that we control or it is
 * invented. So the model is asked for Section 2 only, and the three sections are assembled
 * deterministically around it. A side effect worth stating: a truncated generation cannot remove a
 * heading or a reference, because the model never owned them.
 */

export const BRAND = {
  title: "المساعد القحوي: الاستشاري السريري في إجابتك الطبية",
  subtitle: "مستشفى الأنهار التخصصي — بوابة الاستشارات السريرية المتقدمة",
  // Short form for the JSON/health payload and the browser tab.
  short: "بوابة الأنهار السريرية",
};

/**
 * The Workers AI model id.
 *
 * `@cf/meta/llama-3.3-70b-instruct` is the name in the directive and in the Android settings copy.
 * The `-fp8-fast` variant of the same model is roughly twice as fast for a full 2048-token answer and
 * is a drop-in replacement; it is exposed as a Worker variable (`MODEL_ID`) rather than hard-coded so
 * the latency budget can be tuned without a code change. The string in the JSON `model` field stays
 * `llama-3.3-70b-instruct` either way, because that is what the app displays and what the directive
 * asks for.
 */
export const MODEL_ID = "@cf/meta/llama-3.3-70b-instruct";
export const MODEL_LABEL = "llama-3.3-70b-instruct";

/**
 * Inference parameters, named by the directive.
 *
 * `max_tokens: 2048` is the truncation fix: the field was previously produced at the model's default
 * budget, which cut a severe-malaria answer mid-phrase ("أرتيسونات: يمكن أن يُست..."). `temperature:
 * 0.2` keeps a dosing answer repeatable — at 0.7 the same question returned 2.4 mg/kg and 2.0 mg/kg on
 * consecutive runs.
 */
export const INFERENCE = Object.freeze({
  max_tokens: 2048,
  temperature: 0.2,
});

/** The three mandated section headings. Exact strings; asserted by the local suite. */
export const SECTIONS = Object.freeze({
  one: "[القسم الأول: المرجع المحلي وبروتوكول مستشفى الأنهار]",
  two: "[القسم الثاني: التقييم التكاملي والدراسات السريرية]",
  three: "[القسم الثالث: المراجع وروابط الأبحاث المعتمدة]",
});

/** Never let one request pin the runtime; the app's own read timeout is 40 s. */
export const DEFAULT_TIMEOUT_MS = 38_000;

const enc = (s) => encodeURIComponent(s);

// ---------------------------------------------------------------------------------------------
// Clinical mandate (system prompt)
// ---------------------------------------------------------------------------------------------

/**
 * The system prompt.
 *
 * Kept compact on purpose: it is prepended to every call, so every extra paragraph is paid on every
 * request. Each clause below exists because a specific failure was observed on this gateway:
 *
 *  - the artesunate mandate, because the model volunteered chloroquine for severe malaria;
 *  - the ABG/CXR suppression, because every case came back with "ABG and chest X-ray";
 *  - the no-fabricated-identifier rule, because a plausible-looking PMID was returned once;
 *  - "Section 2 only", because the model re-labelled its own prose as hospital protocol.
 */
export const SYSTEM_PROMPT = [
  "أنت المساعد القحوي، الاستشاري السريري الرقمي لمستشفى الأنهار التخصصي.",
  "مهمتك: إجابة الطبيب بدقة سريرية عالية، باللغة التي كتب بها سؤاله.",
  "",
  "قواعد إلزامية غير قابلة للتفاوض:",
  "1. اكتب القسم الثاني فقط: التقييم التكاملي (التشخيص التفريقي مرتباً بالأرجح، مع ما يدعمه وما ينفيه من معطيات السؤال)، ثم الخطة التشخيصية والعلاجية.",
  "2. لا تُخرج عناوين أقسام ولا قوائم مراجع ولا روابط؛ القسمان الأول والثالث يُبنيان في الخادم من بروتوكولات المستشفى وروابط موثقة.",
  "3. الملاريا المنجلية الشديدة: الخط الأول هو أرتيسونات وريدياً 2.4 ملغم/كغم (الوزن الفعلي) عند الساعة 0 و12 و24 ثم مرة يومياً حتى يُحتمل الفم. لا تذكر الكلوروكين لعلاج الملاريا الشديدة إطلاقاً؛ الكلوروكين للمتصورة غير المنجلية الحساسة فقط.",
  "4. لا تطلب غاز الدم الشرياني ولا صورة الصدر روتينياً. يُطلبان فقط عند SpO2 أقل من 92%، أو ضائقة تنفسية موثقة (تنفس أكثر من 24، استخدام عضلات مساعدة)، أو اشتباه وذمة رئوية أو حماض.",
  "5. كل جرعة تُقدَّم كجرعة مرجعية منسوبة (هاريسون / منظمة الصحة العالمية / سجل أدوية المستشفى)، لا كأمر علاجي لهذا المريض، مع تعديل وظائف الكلى والوزن.",
  "6. ممنوع اختلاق PMID أو DOI أو عنوان إرشاد أو رقم فصل. إن لم تتوفر المعلومة فاكتب: غير متوفر في المرجع المحلي.",
  "7. تُقبل تحديثات منظمة الصحة العالمية وتنبيهاتها لعامي 2024 و2025 كمرجع معتمد؛ لا ترفضها بحجة الحداثة.",
  "8. عند نقص المعطيات قل ذلك صراحة واذكر المعطى الواحد الذي سيغيّر الترتيب.",
].join("\n");

// ---------------------------------------------------------------------------------------------
// Condition detection and the reference engine
// ---------------------------------------------------------------------------------------------

/**
 * Keyword map for the reference links and the local protocol.
 *
 * Arabic keys are matched after the light normalisation below (hamza forms, taa marbuta, alef
 * maqsura), because a clinician typing "الملاريا" and one typing "ملاريا" mean the same thing and both
 * must reach the same protocol block.
 */
const CONDITION_KEYS = [
  {
    id: "malaria",
    label: { ar: "الملاريا", en: "malaria" },
    query: "malaria",
    keys: ["malaria", "falciparum", "plasmodium", "ملاريا", "المنجلية", "بلازموديوم", "البرداء"],
  },
  {
    id: "paracetamol",
    label: { ar: "الباراسيتامول (الأسيتامينوفين)", en: "paracetamol / acetaminophen" },
    query: "acetaminophen",
    keys: ["paracetamol", "acetaminophen", "tylenol", "باراسيتامول", "اسيتامينوفين", "خافض حرارة", "حرارة الطفل"],
  },
  {
    id: "sepsis",
    label: { ar: "الإنتان والصدمة الإنتانية", en: "sepsis / septic shock" },
    query: "sepsis",
    keys: ["sepsis", "septic", "إنتان", "انتان", "الصدمة الإنتانية"],
  },
  {
    id: "acs",
    label: { ar: "المتلازمة الإكليلية الحادة", en: "acute coronary syndrome" },
    query: "acute coronary syndrome",
    keys: ["myocardial infarction", "stemi", "nstemi", "acute coronary", "احتشاء", "إكليلي", "اكليلي", "قلب حاد"],
  },
  {
    id: "pneumonia",
    label: { ar: "الالتهاب الرئوي", en: "pneumonia" },
    query: "pneumonia",
    keys: ["pneumonia", "التهاب رئوي", "رئوي"],
  },
  {
    id: "aki",
    label: { ar: "الإصابة الكلوية الحادة", en: "acute kidney injury" },
    query: "acute kidney injury",
    keys: ["acute kidney", "aki", "كلوية حادة", "قصور كلوي", "فشل كلوي"],
  },
  {
    id: "asthma",
    label: { ar: "الربو الحاد", en: "acute asthma" },
    query: "asthma",
    keys: ["asthma", "ربو", "أزمة ربوية", "ازمة ربوية"],
  },
];

/** Light Arabic normalisation, mirroring the app's own matcher so both agree on "ملاريا". */
export function normalise(text) {
  return String(text || "")
    .replace(/[\u064B-\u0652\u0670]/g, "")
    .replace(/[\u0623\u0625\u0622]/g, "\u0627")
    .replace(/\u0649/g, "\u064A")
    .replace(/\u0629/g, "\u0647")
    .toLowerCase();
}

export function detectCondition(question) {
  const hay = normalise(question);
  if (!hay.trim()) return null;
  for (const c of CONDITION_KEYS) {
    if (c.keys.some((k) => hay.includes(normalise(k)))) return c;
  }
  return null;
}

/**
 * The search phrase used for links when no known condition matches.
 *
 * Strips the conversational scaffolding an Arabic or English question tends to start with, keeps the
 * clinical nouns, and caps the length — a 400-character question is not a search query, and pasting one
 * into PubMed returns nothing.
 */
export function fallbackQuery(question) {
  const cleaned = String(question || "")
    .replace(/[؟?].*$/s, "")
    .replace(/\b(ما|ماذا|كيف|هل|متى|لماذا|أرجو|ارجو|please|what|how|is|are|should|the|a|an)\b/gi, " ")
    .replace(/[^\p{L}\p{N}\s/+-]/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
  const words = cleaned.split(" ").filter(Boolean).slice(0, 8);
  return words.join(" ") || "clinical";
}

/**
 * Verified reference links for a question.
 *
 * Two PubMed entry points (therapy, and guidelines by publication type) and two WHO entry points. The
 * WHO *publications* link is the one the directive specifies; the guidelines index is carried beside it
 * because it is a stable, always-resolving page — if a topic filter on the publications index returns
 * nothing for an unusual string, the clinician still has one working route to WHO normative guidance.
 */
export function referencesFor(question) {
  const condition = detectCondition(question);
  const query = condition ? condition.query : fallbackQuery(question);
  const label = condition ? condition.label.ar : query;
  return [
    {
      label: `PubMed — علاج ${label} (Clinical Queries)`,
      url: `https://pubmed.ncbi.nlm.nih.gov/?term=${enc(query + " therapy")}`,
    },
    {
      label: `PubMed — إرشادات ومراجعات منهجية: ${label}`,
      url: `https://pubmed.ncbi.nlm.nih.gov/?term=${enc(
        `(${query}) AND ("Practice Guideline"[pt] OR "Systematic Review"[pt] OR "Meta-Analysis"[pt])`
      )}`,
    },
    {
      label: `منظمة الصحة العالمية — منشورات ${label}`,
      url: `https://www.who.int/publications/i?healthtopics=${enc(query)}`,
    },
    {
      label: "منظمة الصحة العالمية — الإرشادات السريرية المعتمدة",
      url: "https://www.who.int/publications/who-guidelines",
    },
  ];
}

// ---------------------------------------------------------------------------------------------
// Section 1 — the hospital protocol, written in source
// ---------------------------------------------------------------------------------------------

const NO_ROUTINE_IMAGING_AR =
  "لا يُطلب غاز الدم الشرياني ولا تصوير الصدر روتينياً؛ يُطلبان فقط عند SpO2 أقل من 92%، أو ضيق نفس موثق (تنفس أكثر من 24/دقيقة، استخدام عضلات مساعدة)، أو اشتباه وذمة رئوية أو حماض لبني.";

/**
 * The deterministic Section 1 for a recognised condition, or `null`.
 *
 * Every dose here is attributed and is a constant in this file, reviewable in a diff. That is the whole
 * point: the hospital's protocol must be changeable only by changing source, never by a model.
 */
export function localProtocolBlock(question, isArabic = true) {
  const condition = detectCondition(question);
  if (!condition) return null;

  if (condition.id === "malaria") {
    return [
      "**تأكيد التشخيص:** مسحة دم كثيفة ورقيقة بصبغة جيمزا، مع اختبار تشخيص سريع (RDT). تُكرَّر المسحة كل 8–12 ساعة حتى ثلاث مرات عند السلبية، وتُحدَّد كثافة الطفيليات.",
      "",
      "**الخط الأول — الملاريا المنجلية الشديدة:** أرتيسونات وريدياً **2.4 ملغم/كغم** بالوزن الفعلي عند الساعة **0 و12 و24**، ثم مرة واحدة يومياً حتى يُحتمل العلاج الفموي، ثم دورة أكت كاملة.",
      "المصدر: Harrison 21e الفصل 225؛ WHO Guidelines for Malaria 2023.",
      "",
      "**عند تعذّر الأرتيسونات:** أرتيميثر عضلياً، أو كينين بالتنقيط الوريدي مع مراقبة سكر الدم والتخطيط.",
      "",
      "**تحذير بروتوكولي:** الكلوروكين **لا** يُستخدم في الملاريا المنجلية الشديدة (مقاومة واسعة، وفعالية أقل من الأرتيسونات في التجارب). يبقى للمتصورة غير المنجلية الحساسة فقط، مع فحص G6PD قبل البريماكين.",
      "",
      "**الرعاية الداعمة:** سكر الدم متسلسلاً (نقص السكر شائع)، اللاكتات، وظائف الكلى، توازن السوائل دون فرط تحميل في الملاريا الدماغية.",
      "",
      `**التحريات:** ${NO_ROUTINE_IMAGING_AR}`,
    ].join("\n");
  }

  if (condition.id === "paracetamol") {
    return [
      "**الجرعة المرجعية للأطفال (حسب الوزن):** باراسيتامول فموياً **10–15 ملغم/كغم** للجرعة الواحدة، كل 4–6 ساعات عند الحاجة، بحد أقصى **75 ملغم/كغم/يوم** ولا يتجاوز 4 غرام يومياً.",
      "المصدر: BNF for Children؛ Harrison 21e (Acetaminophen).",
      "",
      "**الحساب:** الجرعة (ملغ) = الوزن (كغم) × 10 إلى 15. مثال: 12 كغم ← 120–180 ملغ للجرعة.",
      "",
      "**تحذيرات:** لا تُجمع مع مستحضرات أخرى تحتوي باراسيتامول (خطر الجرعة الزائدة الخفية). في القصور الكبدي أو سوء التغذية الشديد تُخفَّض الجرعة اليومية. جرعة السمية ≥ 150 ملغم/كغم — يُقيَّم فوراً ويُعطى N-acetylcysteine حسب بروتوكول التسمم.",
      "",
      "**الزحار/الحمى عند الطفل:** الباراسيتامول خافض حرارة، وليس مضاداً حيوياً؛ تقييم مصدر الحمى لا يُستبدل به.",
    ].join("\n");
  }

  if (condition.id === "sepsis") {
    return [
      "**حزمة الساعة الأولى:** مزارع الدم قبل المضادات ما لم تؤخرها، مضاد حيوي واسع الطيف خلال ساعة من تشخيص الصدمة الإنتانية، وبلورة 30 مل/كغم عند انخفاض الضغط أو لاكتات ≥ 4 ملي مول/ل مع إعادة تقييم بعد كل 500 مل.",
      "",
      "**الضغط:** نورإبينفرين خط أول عندما يبقى MAP أقل من 65 ملم زئبق رغم السوائل؛ يُضاف فازوبريسين بدل الرفع غير المحدود للنورإبينفرين.",
      "المصدر: Surviving Sepsis Campaign 2021.",
      "",
      `**التحريات:** لاكتات متسلسل، مزرعتان دمويتان، تعداد دم ووظائف كلى وكبد وتخثر. ${NO_ROUTINE_IMAGING_AR}`,
    ].join("\n");
  }

  // Recognised but not protocol-anchored here: say so rather than inventing hospital policy.
  return [
    `**لا يوجد بروتوكول داخلي مخصص لـ«${condition.label.ar}» في هذه البوابة.** الموقف المعتمد أعلاه غير متوفر، والقسم الثاني يقيّم الحالة من المراجع العالمية المذكورة في القسم الثالث.`,
    `**التحريات:** ${NO_ROUTINE_IMAGING_AR}`,
  ].join("\n");
}

// ---------------------------------------------------------------------------------------------
// Section 3 — references, rendered deterministically
// ---------------------------------------------------------------------------------------------

export function referencesSection(question) {
  const refs = referencesFor(question);
  const condition = detectCondition(question);
  const scope = condition ? condition.label.ar : "الاستفسار كما ورد";
  return [
    `**النطاق:** ${scope}`,
    "",
    ...refs.map((r) => `- [${r.label}](${r.url})`),
    "",
    "> التحديثات والتنبيهات الوبائية الصادرة عن منظمة الصحة العالمية لعامي 2024 و2025 مقبولة كمرجع معتمد. لم تُختلق أي PMID أو DOI أو رابط في هذا القسم؛ جميع الروابط مُولَّدة آلياً من قوالب ثابتة.",
  ].join("\n");
}

// ---------------------------------------------------------------------------------------------
// Assembly
// ---------------------------------------------------------------------------------------------

/**
 * Wraps the model's Section 2 body with the deterministic Section 1 and Section 3.
 *
 * @param modelBody the model's answer, already trimmed.
 * @param question  the original question (used for condition detection and links).
 * @param truncated set by the caller when the generation hit the token ceiling.
 */
export function assembleAnswer(modelBody, question, truncated = false) {
  const body = String(modelBody || "").trim();
  const local = localProtocolBlock(question, true);
  const lines = [];

  lines.push(SECTIONS.one, "", local ? local : [
    "**لا يوجد بروتوكول محلي مطابق لهذا الاستفسار.** يُعتمد القسم الثاني، وتُذكر المراجع في القسم الثالث.",
  ].join("\n"), "");

  lines.push(SECTIONS.two, "");
  if (body) {
    lines.push(body);
  } else {
    lines.push("لم يُعِد النموذج نصاً قابلاً للاستخدام. أعد المحاولة، أو اضغط على أحد الأسئلة الجاهزة.");
  }
  if (truncated) {
    lines.push("", "> اكتمل حدّ التوليد قبل نهاية الإجابة. أعد السؤال لجزء أضيق (مثلاً الجرعة وحدها أو التشخيص التفريقي وحده) للحصول على نص كامل.");
  }
  lines.push("");

  lines.push(SECTIONS.three, "", referencesSection(question));

  return lines.join("\n");
}

/**
 * Did the generation stop at the ceiling?
 *
 * Two independent signals, because neither is reliable alone: Workers AI reports `usage.completion_tokens`,
 * and a truncated Arabic sentence usually ends without terminal punctuation. Requiring *both* avoids
 * flagging a deliberately terse answer that simply ends in a full stop.
 */
export function looksTruncated(text, aiResult) {
  const raw = String(text || "").trim();
  if (!raw) return false;
  const used = Number(aiResult && aiResult.usage && aiResult.usage.completion_tokens);
  const nearCeiling = Number.isFinite(used) && used >= INFERENCE.max_tokens - 8;
  const noTerminal = !/[.!؟?…»)\]]$/.test(raw);
  if (Number.isFinite(used)) return nearCeiling && noTerminal;
  // No usage block: only a very long, unterminated answer is treated as truncated.
  return raw.length > 1500 && noTerminal;
}

// ---------------------------------------------------------------------------------------------
// Prompt building
// ---------------------------------------------------------------------------------------------

/**
 * The user message: the clinician's question plus the deterministic protocol context.
 *
 * The context is passed to the model so Section 2 can *build on* the hospital's position instead of
 * contradicting it. It is not a cage: the model may disagree, but it must do so explicitly (clause 5
 * of the mandate), which is exactly what a consultant would do.
 */
export function buildUserMessage(question) {
  const local = localProtocolBlock(question, true);
  if (!local) return `سؤال الطبيب:\n${question}`;
  return [
    "بروتوكول المستشفى لهذا الموضوع (يُعرض للطبيب في القسم الأول — لا تعده كتابةً، ابنِ عليه في القسم الثاني):",
    local,
    "",
    `سؤال الطبيب:\n${question}`,
  ].join("\n");
}

export function buildPrompt(question) {
  return { system: SYSTEM_PROMPT, user: buildUserMessage(question) };
}

// ---------------------------------------------------------------------------------------------
// HTTP: CORS, envelopes, routing
// ---------------------------------------------------------------------------------------------

/**
 * CORS on **every** response, including errors and the HTML page.
 *
 * `*` rather than an origin allow-list: the gateway is public by design (the APK has no origin, and the
 * simulator may be opened from a file or from any host), and it holds no credentials or user data.
 * Preflight is answered before any routing so a browser never fails on a custom header.
 */
export const CORS_HEADERS = Object.freeze({
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Accept",
  "Access-Control-Max-Age": "86400",
});

const JSON_HEADERS = Object.freeze({
  ...CORS_HEADERS,
  "Content-Type": "application/json; charset=utf-8",
  "Cache-Control": "no-store",
});

const HTML_HEADERS = Object.freeze({
  ...CORS_HEADERS,
  "Content-Type": "text/html; charset=utf-8",
  // The simulator is a single self-contained document; cache it briefly at the edge so a second open is
  // instant, but never let a stale copy outlive a deploy.
  "Cache-Control": "public, max-age=300",
  "X-Content-Type-Options": "nosniff",
});

/** The JSON envelope the Android app reads. `response` must stay the first field the app can find. */
export function jsonBody(response, extra = {}) {
  return JSON.stringify({
    response,
    status: "success",
    model: MODEL_LABEL,
    gateway: "al-anhar",
    ...extra,
  });
}

export function jsonResponse(payload, status = 200, extraHeaders = {}) {
  return new Response(
    typeof payload === "string" ? payload : JSON.stringify(payload),
    { status, headers: { ...JSON_HEADERS, ...extraHeaders } }
  );
}

export function errorResponse(status, message, extra = {}) {
  return jsonResponse(
    {
      response: message, // the app degrades gracefully on a blank body; a sentence is better
      status: "error",
      model: MODEL_LABEL,
      ...extra,
    },
    status
  );
}

export function htmlResponse(html, status = 200) {
  return new Response(html, { status, headers: HTML_HEADERS });
}

/** Extracts the text from whatever the Workers AI binding returned. */
export function extractAiText(result) {
  if (result == null) return "";
  if (typeof result === "string") return result;
  if (typeof result.response === "string") return result.response;
  if (Array.isArray(result.choices) && result.choices.length) {
    const first = result.choices[0] || {};
    if (first.message && typeof first.message.content === "string") return first.message.content;
    if (typeof first.text === "string") return first.text;
  }
  if (typeof result.text === "string") return result.text;
  if (typeof result.output === "string") return result.output;
  return "";
}

/**
 * The whole gateway, minus the AI call.
 *
 * @param request  the incoming Request.
 * @param options  { runModel: (prompt) => Promise<result>, simulatorHtml: string, modelId, timeoutMs }
 */
export async function handleRequest(request, options) {
  const opts = options || {};
  const method = (request.method || "GET").toUpperCase();

  if (method === "OPTIONS") {
    // 204 with no body: preflight only needs the headers.
    return new Response(null, { status: 204, headers: { ...CORS_HEADERS } });
  }

  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";

  if (method === "GET" && path === "/health") {
    return jsonResponse({
      status: "ok",
      model: MODEL_LABEL,
      modelId: opts.modelId || MODEL_ID,
      brand: BRAND.title,
      inference: INFERENCE,
      sections: SECTIONS,
      time: new Date().toISOString(),
    });
  }

  if (method === "GET" && (path === "/" || path === "/index.html" || path === "/simulator")) {
    return htmlResponse(opts.simulatorHtml || "");
  }

  if (method === "GET" && path === "/favicon.ico") {
    return new Response(null, { status: 204, headers: { ...CORS_HEADERS } });
  }

  if (method === "POST" && (path === "/" || path === "/api" || path === "/ask")) {
    return handleAsk(request, opts);
  }

  if (method === "GET" && path !== "/") {
    // An unknown GET is a mistyped path, not an error in the clinic. Say where the UI is.
    return errorResponse(404, `مسار غير معروف: ${path}. الواجهة على / والمحطّة الصحية على /health.`, {
      simulator: "/",
    });
  }

  return errorResponse(405, `الطريقة ${method} غير مدعومة على ${path}. استخدم GET للواجهة أو POST للاستشارة.`);
}

async function handleAsk(request, opts) {
  const started = Date.now();

  let payload;
  try {
    payload = await request.json();
  } catch (e) {
    return errorResponse(400, "النص المُرسل ليس JSON صالحاً. الصيغة المطلوبة: {\"prompt\": \"...\"}");
  }

  const question = typeof payload === "string" ? payload : payload && payload.prompt;
  if (typeof question !== "string" || !question.trim()) {
    return errorResponse(400, "الحقل prompt مطلوب وغير فارغ.");
  }
  if (question.length > 20_000) {
    return errorResponse(413, "السؤال أطول من الحد المسموح (20000 حرف).");
  }

  if (typeof opts.runModel !== "function") {
    return errorResponse(503, "مزوّد الاستدلال غير مربوط بهذه النسخة من البوابة (env.AI مفقود).", {
      hint: "أضف [ai] binding = \"AI\" في wrangler.toml ثم أعد النشر.",
    });
  }

  const prompt = buildPrompt(question.trim());
  const timeoutMs = Number(opts.timeoutMs) || DEFAULT_TIMEOUT_MS;

  let result;
  try {
    result = await withTimeout(
      opts.runModel({ prompt: prompt.user, system: prompt.system, question: question.trim() }),
      timeoutMs
    );
  } catch (err) {
    const timedOut = err && err.code === "GATEWAY_TIMEOUT";
    return errorResponse(
      timedOut ? 504 : 502,
      timedOut
        ? `انتهت مهلة التوليد (${Math.round(timeoutMs / 1000)} ثانية) قبل اكتمال الإجابة. أعد المحاولة أو اسأل عن جزء أضيق.`
        : `تعذّر إكمال الاستدلال: ${(err && err.message) || "خطأ غير معروف"}`,
      { latency_ms: Date.now() - started }
    );
  }

  const text = extractAiText(result).trim();
  if (!text) {
    return errorResponse(502, "أعاد مزوّد الاستدلال نصاً فارغاً. أعد المحاولة.", {
      latency_ms: Date.now() - started,
    });
  }

  const truncated = looksTruncated(text, result);
  const answer = assembleAnswer(text, question.trim(), truncated);

  return jsonResponse(
    JSON.parse(
      jsonBody(answer, {
        truncated,
        latency_ms: Date.now() - started,
        condition: (detectCondition(question) || {}).id || null,
        references: referencesFor(question),
      })
    )
  );
}

/** Rejects with a distinguishable error instead of leaving the request open until the runtime kills it. */
export function withTimeout(promise, ms) {
  let timer;
  const guard = new Promise((_, reject) => {
    timer = setTimeout(() => {
      const err = new Error(`generation exceeded ${ms} ms`);
      err.code = "GATEWAY_TIMEOUT";
      reject(err);
    }, ms);
  });
  return Promise.race([promise, guard]).finally(() => clearTimeout(timer));
}
