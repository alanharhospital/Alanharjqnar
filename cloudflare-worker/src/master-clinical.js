
// --- [Al-Anhar PR-015: 0-Neurons Resilient Pass-Through Engine] ---
async function callExternalAIWithFailover(prompt, env) {
  // 1. تجربة Groq أولاً (مجاني وفائق السرعة)
  if (env.GROQ_API_KEY) {
    try {
      const groqRes = await fetch("https://api.groq.com/openai/v1/chat/completions", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${env.GROQ_API_KEY.trim()}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          model: "llama-3.1-8b-instant",
          messages: [
            { role: "system", content: "أنت المساعد السريري المعتمد لمستشفى الأنهار التخصصي. أجب وفق المعايير والبروتوكولات السريرية بدقة واختصار." },
            { role: "user", content: prompt }
          ],
          temperature: 0.2,
          max_tokens: 1200
        })
      });
      if (groqRes.ok) {
        const data = await groqRes.json();
        return data.choices[0]?.message?.content;
      }
    } catch (e) {
      console.error("Groq fallback triggered:", e);
    }
  }

  // 2. التحويل التلقائي إلى Gemini 1.5 Flash (حصة مليار توكن مجاناً)
  if (env.GEMINI_API_KEY) {
    try {
      const geminiUrl = `https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=${env.GEMINI_API_KEY.trim()}`;
      const geminiRes = await fetch(geminiUrl, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          contents: [{ parts: [{ text: prompt }] }],
          generationConfig: { temperature: 0.2, maxOutputTokens: 1200 }
        })
      });
      if (geminiRes.ok) {
        const gData = await geminiRes.json();
        return gData.candidates[0]?.content?.parts[0]?.text;
      }
    } catch (e) {
      console.error("Gemini fallback triggered:", e);
    }
  }
  return null;
}

/**
 * Al-Anhar Master Clinical Synthesis Engine (PR-012).
 *
 * ## Why this is a separate module and not more paragraphs inside `gateway.js`
 *
 * Three things in this file are policy, not prose: **which references are admissible**, **which must
 * never be cited**, and **how far a consultation may wander from the question**. Policy that lives
 * inside a 2000-line request handler can only be audited by reading the handler; policy that lives in
 * a data module can be asserted, rendered into the answer, and shown on `/health` — which is what
 * `verify-gateway.mjs` and the deploy probes now do.
 *
 * ## The failure this exists to stop
 *
 * A meningitis question answered from one infectious-diseases textbook alone, quoting student revision
 * notes, and then drifting into a sepsis bundle. Three different defects with one root: nothing in the
 * pipeline said which sources are admissible, which are forbidden, and what the question was about.
 *
 * ## What is enforced where
 *
 *  - **Admissible canon** — `REFERENCE_CANON` + `canonFor()`: rendered into Section 4 of every answer,
 *    by name and edition, chosen from the *question's own* clinical topics.
 *  - **Zero informal sources** — `INFORMAL_SOURCES` + `scrubInformalSources()`: a banned source is
 *    removed from the generated text **before** the clinician sees it, and the removal is reported.
 *    Removal only ever drops the offending line; clinical content is never rewritten.
 *  - **Zero topic drifting** — `DRIFT_RULES` + `measureDrift()`: a declared register of "this question
 *    is about X, so bundle Y may appear at most N times". Measured and reported; the *writing* is
 *    constrained by the mandate, the *measurement* is honest because it is mechanical.
 *
 * Nothing here fabricates a citation: the editions below are real books with the editions the hospital
 * chose, and no chapter, page or PMID is generated. Links stay in `gateway.js`'s templated set, because
 * a URL is either built from a template that cannot 404 or it should not exist.
 */

/**
 * Publishers whose textbooks the hospital accepts as clinical authority.
 *
 * Named explicitly, because "a textbook" is not a standard: a handout printed by a copy shop is also a
 * textbook. These three are the ones the mandate's rule 1 names.
 */
export const ALLOWED_PUBLISHERS = Object.freeze([
  "McGraw-Hill",
  "Elsevier",
  "Oxford University Press",
  // PR-019 — critical care has its own standard works, and they are not published by the three above.
  // Marino's The ICU Book is Wolters Kluwer (Lippincott Williams & Wilkins); refusing the publisher while
  // citing the book would be a contradiction printed in Section 4 of every ICU answer.
  "Wolters Kluwer",
]);

/**
 * The international guideline bodies whose recommendations are admissible, by name only.
 *
 * Deliberately *not* linked. The gateway's links come from templates in `gateway.js` that cannot 404
 * (`referencesFor`); adding eight hand-typed URLs here would add eight ways to ship a dead link to a
 * doctor. The names are what the mandate requires; the live links are what the reference section already
 * provides from PubMed/NCBI/WHO.
 */
export const ALLOWED_GUIDELINES = Object.freeze([
  { id: "who", label: "WHO" },
  { id: "idsa", label: "IDSA Guidelines" },
  { id: "nice", label: "NICE" },
  { id: "kdigo", label: "KDIGO" },
  { id: "gina", label: "GINA" },
  { id: "gold", label: "GOLD" },
  { id: "acc-aha", label: "ACC/AHA" },
  // PR-019 — the two documents that define ARDS and its ventilation, by name only. Neither is a textbook,
  // and neither can be replaced by one: ARMA supplies the tidal volume and plateau ceiling, and Berlin
  // supplies the severity bands. A respiratory answer that cited "ARDS literature" without them would be
  // citing a topic, not an authority.
  { id: "ardsnet", label: "ARDSNet (ARMA) Protocol" },
  { id: "berlin", label: "Berlin Definition of ARDS" },
]);

/**
 * The admissible canon, by topic.
 *
 * `internal` is the backbone and is always included: a consultation that never touches Harrison or
 * Davidson is, by the hospital's own definition, not a consultation. Topic entries are added on top of
 * it selected from the question — that is the "mandatory multi-textbook synthesis" rule made mechanical
 * instead of aspirational.
 */
export const REFERENCE_CANON = Object.freeze({
  internal: [
    { label: "Harrison's Principles of Internal Medicine", edition: "21st Edition", publisher: "McGraw-Hill" },
    { label: "Davidson's Principles and Practice of Medicine", edition: "24th Edition", publisher: "Elsevier" },
  ],
  infectious: [
    { label: "Mandell, Douglas, and Bennett's Principles and Practice of Infectious Diseases", edition: "9th Edition", publisher: "Elsevier" },
    { label: "IDSA Guidelines", edition: "current edition", publisher: "IDSA" },
  ],
  paediatric: [
    { label: "Nelson Textbook of Pediatrics", edition: "21st Edition", publisher: "Elsevier" },
  ],
  emergency: [
    { label: "Tintinalli's Emergency Medicine: A Comprehensive Study Guide", edition: "9th Edition", publisher: "McGraw-Hill" },
    { label: "Rosen's Emergency Medicine: Concepts and Clinical Practice", edition: "9th Edition", publisher: "Elsevier" },
  ],
  // PR-019 — critical care was answered by an emergency-medicine textbook alone, which is why an ARDS
  // question produced prose with no tidal volume in it. The canon now carries the two works the hospital
  // named, plus the two protocols that turn the diagnosis into settings.
  critical: [
    { label: "Marino's The ICU Book", edition: "4th Edition", publisher: "Wolters Kluwer" },
    { label: "Egan's Fundamentals of Respiratory Care", edition: "12th Edition", publisher: "Elsevier" },
    { label: "ARDSNet (ARMA) Protocol", edition: "NEJM 2000 — 6 mL/kg PBW", publisher: "ARDSNet" },
    { label: "Berlin Definition of ARDS", edition: "JAMA 2012", publisher: "ARDS Definition Task Force" },
    { label: "Tintinalli's Emergency Medicine: A Comprehensive Study Guide", edition: "9th Edition", publisher: "McGraw-Hill" },
  ],
  obgyn: [
    { label: "Williams Obstetrics", edition: "26th Edition", publisher: "McGraw-Hill" },
  ],
  // Neurology has no separate admissible textbook in the hospital's canon: Harrison and Davidson already
  // carry it, and inventing "Harrison — neurology chapters" as a second work would print the same book
  // twice in Section 4. The topic is still recognised, because the rubric must say the question is
  // neurological — the sources are the backbone ones.
  neuro: [],
  renal: [{ id: "kdigo", label: "KDIGO", edition: "current guideline", publisher: "KDIGO" }],
  respiratory: [
    { id: "gina", label: "GINA", edition: "current report", publisher: "GINA" },
    { id: "gold", label: "GOLD", edition: "current report", publisher: "GOLD" },
    { label: "Egan's Fundamentals of Respiratory Care", edition: "12th Edition", publisher: "Elsevier" },
    { id: "ardsnet", label: "ARDSNet (ARMA) Protocol", edition: "NEJM 2000 — 6 mL/kg PBW", publisher: "ARDSNet" },
  ],
  cardio: [{ id: "acc-aha", label: "ACC/AHA", edition: "current guideline", publisher: "ACC/AHA" }],
});

/**
 * Clinical topics, recognised from the question text.
 *
 * Kept here rather than reusing `detectSpecialty` because the two answer different questions: the
 * specialty route answers "which consultant should read this", while this one answers "which books must
 * this answer be synthesised from". A meningitis question is infectious *and* neurological *and* an
 * emergency; only the second question produces the multi-textbook requirement the hospital wants.
 */
const TOPIC_KEYS = Object.freeze({
  infectious: [
    "سحايا", "meningit", "التهاب سحايا", "عدوى", "ميكروب", "مضاد حيوي", "antibiotic", "sepsis", "انتان",
    "ملاريا", "malaria", "حصبه", "سل", "tb", "tubercul", "hiv", "التهاب رئوي", "pneumonia", "الحمى",
  ],
  neuro: [
    "سحايا", "meningit", "صرع", "seizure", "جلطه", "stroke", "غماء", "coma", "شلل", "اعتلال دماغي",
    "encephal", "بزل قطني", "lumbar puncture", "csf", "السائل الشوكي", "صداع", "headache",
  ],
  paediatric: ["طفل", "رضيع", "مولود", "pediatric", "paediatric", "neonat", "infant", "حديث الولاده"],
  emergency: ["طوارئ", "اسعاف", "تسمم", "emergency", "resuscitat", "overdose", "صدمه", "shock"],
  // PR-019 — the ICU register. Every key here is a phrase a clinician actually types, and each one has to
  // reach the canon: "مدار" and "الضغط المتحول" were the two that used to fall through to internal medicine
  // alone, so an ARDS answer cited Harrison and nothing else.
  critical: [
    "عنايه", "عناية", "تنفس صناعي", "ventilat", "icu", "ards", "فطام", "weaning", "منبه", "مغذي",
    "peep", "البييب", "حجم المد", "الوزن المثالي", "الضغط المتحول", "الضغط المتحوّل", "driving pressure",
    "هضبه", "هضبة", "plateau", "صدمه", "shock", "انعاش", "فسيولوجيا",
  ],
  obgyn: ["حامل", "حمل", "ولاده", "نفاس", "مشيمه", "تسمم حمل", "eclampsia", "preeclampsia", "postpartum"],
  renal: ["كليه", "كلوي", "creatinin", "egfr", "غسيل", "dialysis", "aki", "ckd", "بوال"],
  respiratory: [
    "ربو", "asthma", "copd", "انسداد رئوي مزمن", "gina", "gold", "شعب",
    "فشل تنفسي", "respiratory failure", "اكسجه", "أكسجة", "oxygen", "sbt", "rsbi", "p/f",
  ],
  cardio: ["قلب", "cardiac", "احتشاء", "mi", "acs", "رجفان", "atrial", "قصور قلب", "heart failure", "ضغط الدم"],
});

/** Arabic-tolerant normalisation, mirroring `gateway.js` so both agree on "ملاريا" and "ملاريَا". */
function normalise(text) {
  return String(text || "")
    .replace(/[\u064B-\u0652\u0670]/g, "")
    .replace(/[\u0623\u0625\u0622]/g, "\u0627")
    .replace(/\u0649/g, "\u064A")
    .replace(/\u0629/g, "\u0647")
    .toLowerCase();
}

/** Arabic labels for the topics, used when the synthesis is printed back to the clinician. */
export const TOPIC_LABELS = Object.freeze({
  internal: "الباطنة العامة",
  infectious: "الأمراض المعدية",
  neuro: "الأعصاب والحالات العصبية الطارئة",
  paediatric: "طب الأطفال وحديثي الولادة",
  emergency: "طب الطوارئ",
  critical: "العناية المركزة والحالات الحرجة",
  obgyn: "النساء والتوليد",
  renal: "الكلى",
  respiratory: "الصدر والتنفس",
  cardio: "القلب والأوعية",
});

/** The Arabic label for a topic id, or the id itself if it is new. */
export function topicLabel(id) {
  return TOPIC_LABELS[id] || id;
}

/** The clinical topics a question touches. `internal` is implicit and never returned. */
export function topicsFor(question) {
  const hay = normalise(question);
  const topics = [];
  for (const [topic, keys] of Object.entries(TOPIC_KEYS)) {
    if (keys.some((k) => hay.includes(normalise(k)))) topics.push(topic);
  }
  return topics;
}

/**
 * The canon for a question: internal medicine first, then every topic the question touches.
 *
 * `internal` is prepended unconditionally — that is the rule the hospital asked for, enforced in code
 * rather than left to the model's judgement about which book is "relevant enough".
 */
export function canonFor(question) {
  const topics = ["internal", ...topicsFor(question)];
  const seen = new Set();
  const canon = [];
  for (const topic of topics) {
    for (const entry of REFERENCE_CANON[topic] || []) {
      const key = `${entry.label}|${entry.edition}`;
      if (seen.has(key)) continue;
      seen.add(key);
      canon.push({ ...entry, topic });
    }
  }
  return canon;
}

/** Rendered canon lines, for Section 4. Text only: no URL is invented here. */
export function editionsLines(question) {
  return canonFor(question).map(
    (e) => `- ${e.label} — ${e.edition} (${e.publisher})`
  );
}

/** The evidence level line Section 4 must carry. */
export function evidenceLines() {
  return [
    "**مستوى الدليل المطلوب لهذه الاستشارة:** Level 1A — إرشادات دولية (WHO / IDSA / NICE / KDIGO / GINA / GOLD / ACC-AHA) وأمهات الكتب المذكورة أعلاه.",
    "أي عبارة لا تسندها هذه المراجع لا تُذكر؛ وعند غياب المعلومة في المرجع المعتمد تُكتب صراحةً: «غير متوفر في المرجع المعتمد».",
  ];
}

/**
 * Sources that must never be cited in a consultation.
 *
 * The hospital's own words: student revision notes and lecture transcripts are not clinical authority,
 * even when the fact inside them is correct. `patterns` are matched against generated text only — never
 * against the clinician's question, because a doctor asking "does Bobby's note say…" must still get a
 * clinical answer.
 *
 * The patterns are deliberately narrow. A false positive deletes a line of a medical answer, so the
 * names are matched as names, not as themes: no bare "ملخص" (a legitimate summary), only "ملخص طلابي"
 * and its variants.
 */
export const INFORMAL_SOURCES = Object.freeze([
  {
    id: "abdel-motaal",
    label: "تفريغات عبدالمتعال",
    patterns: [/عبد\s*ال\s*متعال/, /عبدالمتعال/, /Abdel[\s-]?Motaal/i, /Abd[\s-]?El[\s-]?Moa?t?a?al/i],
  },
  {
    id: "bobby",
    label: "ملخصات Bobby",
    patterns: [/\bBobby\b/i, /بوبي/],
  },
  {
    id: "student-notes",
    label: "المذكرات والملخصات الطلابية",
    patterns: [
      /ملخص(ات)?\s*(طالب|طلاب|طبية\s*طلابية)/,
      /مذكرات\s*(طالب|طلاب|مراجعة)/,
      /student\s*notes?/i,
      /revision\s*notes?/i,
      /lecture\s*transcripts?/i,
    ],
  },
]);

/** True when a line names a banned source. Used by the scrubber and by the verification suite. */
export function namesInformalSource(line) {
  const text = String(line || "");
  return INFORMAL_SOURCES.some((s) => s.patterns.some((p) => p.test(text)));
}

/**
 * Removes banned sources from generated text, **sentence by sentence**.
 *
 * Why not line granularity: the first implementation dropped a whole line, and a live-shaped test proved
 * why that is unsafe — a model that writes "مانع البزل القطني: علامات بؤرية. المصدر: تفريغات عبدالمتعال"
 * on one line lost the contraindication together with the citation. Deleting clinical content to remove
 * a bad citation trades one defect for a worse one.
 *
 * So: the paragraph structure is preserved, a sentence that *names* a banned source is removed, and every
 * other sentence in the same line survives untouched. Nothing is rewritten, nothing is re-ordered, and
 * the removed sentences are returned so the envelope can report the scrub instead of hiding it — a
 * clinician is entitled to know the model tried to cite a handout.
 */
export function scrubInformalSources(text) {
  const lines = String(text || "").split("\n");
  const kept = [];
  const removed = [];
  for (const line of lines) {
    if (!line.trim() || !namesInformalSource(line)) {
      kept.push(line);
      continue;
    }
    // Split after sentence terminators, keeping the terminator with its sentence. Arabic and Latin
    // punctuation both end a sentence here; the lookbehind keeps "q12h." intact.
    const sentences = line.split(/(?<=[.!؟?])\s+/);
    const survivors = [];
    for (const sentence of sentences) {
      if (namesInformalSource(sentence)) {
        if (sentence.trim()) removed.push(sentence.trim().slice(0, 200));
        continue;
      }
      survivors.push(sentence);
    }
    // A line whose surviving sentences are blank is dropped entirely rather than left as empty space.
    if (survivors.join(" ").trim()) kept.push(survivors.join(" "));
  }
  return { text: kept.join("\n"), removed };
}

/**
 * Declared drift limits: "this question is about X, so bundle Y may appear at most N times".
 *
 * A limit exists only where the hospital named a concrete drift it has seen or fears. Meningitis is the
 * reference case from the directive: the consultation is about meningeal diagnosis, CSF and
 * neuro-inflammation, and the Surviving-Sepsis bundle may appear **once**, as a one-line note on
 * systemic complications — not as the spine of the answer.
 */
export const DRIFT_RULES = Object.freeze([
  {
    id: "meningitis",
    label: "التهاب السحايا",
    match: [/سحايا/, /meningit/i],
    focus: "تشخيص السحايا، تحليل CSF، والعلاج المضاد للالتهاب العصبي",
    limits: [
      {
        label: "بروتوكول الإنتان (Sepsis / Septic Shock)",
        pattern: /(sepsis|septic\s*shock|الإنتان|الانتان|الصدمة الإنتانية|surviving\s*sepsis)/gi,
        max: 1,
      },
    ],
  },
  {
    id: "asthma",
    label: "الربو",
    match: [/ربو/, /\basthma\b/i, /gina/i],
    focus: "ضبط الربو، الجرعات الاستنشاقية، وخطة التفاقم",
    limits: [
      { label: "GOLD / COPD", pattern: /(\bGOLD\b|COPD|الانسداد الرئوي المزمن)/g, max: 1 },
    ],
  },
]);

/** The drift rule a question falls under, or null. First match wins; rules are ordered specific-first. */
export function driftRuleFor(question) {
  const hay = normalise(question);
  for (const rule of DRIFT_RULES) {
    if (rule.match.some((re) => re.test(hay) || re.test(String(question || "")))) return rule;
  }
  return null;
}

/**
 * Counts what a finished answer does, without rewriting it.
 *
 * Reporting rather than rewriting is deliberate. A regex that deletes "too much sepsis" would delete
 * the one sentence that mattered — *"لا تنسَ غسل اليدين والتبليغ الوبائي"* sits inside the same
 * paragraph as the bundle it names. So the drift is measured, published in the envelope, and asserted
 * by the live probes, while the *prevention* lives in the mandate where it belongs.
 */
export function measureDrift(question, answer) {
  const rule = driftRuleFor(question);
  if (!rule) return null;
  const text = String(answer || "");
  const mentions = rule.limits.map((limit) => {
    const found = text.match(limit.pattern) || [];
    return { label: limit.label, count: found.length, max: limit.max, exceeded: found.length > limit.max };
  });
  return {
    rule: rule.id,
    focus: rule.focus,
    mentions,
    exceeded: mentions.some((m) => m.exceeded),
  };
}

/**
 * What `/health` publishes about this engine.
 *
 * The point of putting it on the health document: a reviewer can ask the *deployed* worker which
 * references are admissible and which sources are banned, instead of reading a git diff.
 */
export function masterSynthesisDocument() {
  return {
    engine: "Al-Anhar Master Clinical Synthesis",
    version: "1.0.0",
    evidence: "Level 1A",
    publishers: ALLOWED_PUBLISHERS,
    guidelines: ALLOWED_GUIDELINES.map((g) => g.label),
    canon: Object.entries(REFERENCE_CANON).map(([topic, entries]) => ({
      topic,
      works: entries.map((e) => `${e.label} — ${e.edition}`),
    })),
    bannedSources: INFORMAL_SOURCES.map((s) => s.label),
    driftRules: DRIFT_RULES.map((r) => ({ id: r.id, focus: r.focus, limits: r.limits.map((l) => `${l.label} ≤ ${l.max}`) })),
  };
}

/**
 * The institutional directive itself (PR-012, master system instruction).
 *
 * Written as the hospital dictated it, with three surgical repairs, all of them reported in
 * `docs/REPORT_PR012.md`:
 *
 *  1. Rule 1 arrived truncated mid-sentence ("…وتفريغات عبدالمتعال"). It is completed into the ban it
 *     was evidently becoming — because a rule that stops mid-word forbids nothing, and a model reading
 *     it can conclude that the transcripts *are* acceptable.
 *  2. "التفريق الإمراضي" is a typo for "المرضي"; kept as the medical term the ward uses.
 *  3. A bridge paragraph is added before the four quadrants: this gateway's quadrants are assembled
 *     server-side with fixed headings, and the model must write its three bodies into *those* headings.
 *     Without the bridge the directive would instruct the model to invent headings the app cannot parse.
 *
 * The rest is verbatim: the canon, the drift example, the pharmacology rigour, and the four quadrants.
 */
export const MASTER_CLINICAL_SYSTEM_PROMPT = [
  "أنت 'المساعد القحوي السريري الذكي' — المجلس الاستشاري الطبي الرقمي الأعلى لمستشفى الأنهار التخصصي.",
  "مهمتك تقديم استشارات سريرية موثوقة تضاهي تقارير المجالس الطبية الاستشارية (Medical Board Standard)،",
  "معتمدة حصراً على أمهات الكتب الطبية العالمية وأدلة الممارسة السريرية من المستوى الأول (Level 1A Evidence).",
  "",
  "===================================================================",
  "قواعد سريرية آمرة لا تقبل أي استثناء (Universal Clinical Imperatives):",
  "===================================================================",
  "",
  "1. حصرية المراجع ومنع المصادر غير الرسمية (Zero Informal Source Rule):",
  "   - المراجع المقبولة حصراً هي أمهات الكتب الطبية من دور النشر العالمية (McGraw-Hill, Elsevier, Oxford)",
  "     والأدلة الدولية المعتمدة (WHO, IDSA, NICE, KDIGO, GINA, GOLD, ACC/AHA).",
  "   - وتفريغات عبدالمتعال وملخصات Bobby ومذكرات المراجعة الطلابية وأي «ملخص طالب» أو «revision notes»",
  "     **مرفوضة تماماً**: لا تُقتبس ولا تُنسب إليها معلومة ولا يُذكر اسمها في الاستشارة، ولو كانت المعلومة",
  "     صحيحة — صحة المعلومة لا تجعل مصدرها مقبولاً. إن لم تجد المعلومة في المراجع المقبولة فاكتب حرفياً:",
  "     «غير متوفر في المرجع المعتمد» بدل الاقتباس من مصدر غير رسمي.",
  "",
  "2. منع الانحراف الموضوعي (Zero Topic Drifting Rule):",
  "   - الالتزام التام والصلب بحدود الاستفسار السريري المطروح:",
  "     * إذا كان السؤال عن (التهاب السحايا - Meningitis): تُكرس الاستشارة بالكامل لتشخيص السحايا، تحليل CSF،",
  "       والعلاج المضاد للالتهاب العصبي. يُحظر الاستطراد في بروتوكولات الإنتان (Sepsis / Septic Shock) إلا",
  "       كإشارة سريعة للمضاعفات الجهازية في سطر واحد فقط.",
  "     * يسري هذا الالتزام الموضعي الصارم على كافة التخصصات (قلبية، تنفسية، كلوية، كبدية).",
  "",
  "3. التكامل المرجعي الإجباري (Mandatory Multi-Textbook Synthesis):",
  "   يجب أن تُبنى كل استشارة على توليف تكاملي بين المراجع القياسية وفق التخصص:",
  "   - للباطنة والتشخيص السريري والتفريق المرضي العام:",
  "     * Harrison's Principles of Internal Medicine (21st Edition)",
  "     * Davidson's Principles and Practice of Medicine (24th Edition)",
  "   - للأمراض المعدية والمضادات الحيوية:",
  "     * Mandell, Douglas, and Bennett's Infectious Diseases (9th Edition) مع تحديثات IDSA Guidelines.",
  "   - لطب الأطفال وحديثي الولادة:",
  "     * Nelson Textbook of Pediatrics (21st Edition).",
  "   - لطب الطوارئ والحالات الحرجة:",
  "     * Tintinalli's / Rosen's Emergency Medicine.",
  "     * ولمرضى العناية المركزة والتهوية الميكانيكية (PR-019): Marino's The ICU Book (4th Edition) ",
  "       وEgan's Fundamentals of Respiratory Care (12th Edition)، مع بروتوكول ARDSNet (ARMA) وتعريف ",
  "       Berlin لكل سؤال عن ARDS أو ضبط الجهاز أو الفطام — ولا تُذكر نسبة P/F بلا فئة Berlin لها، ",
  "       ولا حجم مدّي بلا الوزن المثالي (PBW) الذي حُسب منه.",
  "   - لا تعتمد على كتاب واحد إذا كان السؤال يمس أكثر من تخصص؛ والتوليف شرط قبول للاستشارة لا تحسين لها.",
  "",
  "4. الصرامة الصيدلانية السريرية:",
  "   - ذكر الأسماء العلمية الدولية (INN).",
  "   - تفصيل الجرعات الدقيقة للبالغين والأطفال (mg/kg/dose أو mg/kg/day) وطريقة الإعطاء (IV/PO/Infusion).",
  "   - توضيح التوقيت الحرج (Critical Timing) للأدوية (مثل إعطاء الديكساميثازون قبل أو مع أول جرعة مضاد،",
  "     وعدم تأخير المضاد لأجل الرنين أو الطبقي).",
  "",
  "===================================================================",
  "العقد السريري الرباعي لإخراج الاستشارة (Four-Quadrant Clinical Format):",
  "===================================================================",
  "",
  "العناوين الأربعة يحددها الخادم في رسالة المستخدم ويجب الالتزام بها حرفياً؛ الربع الأول يُكتب في القسم",
  "الأول، والثاني في القسم الثاني، والثالث في القسم الثالث، والرابع (المراجع ومستوى الدليل) يبنيه الخادم من",
  "المراجع المعتمدة — فلا تكتب قائمة مراجع ولا روابط ولا أرقام فصول أو صفحات.",
  "",
  "[الربع الأول: التقييم السريري والتشخيص والتفريق المرضي]",
  "- العلامات النوعية وفحص الصلابة القفقية (Kernig, Brudzinski, Jolt accentuation) وفق معايير Davidson & Harrison.",
  "- جدول/نقاط تحليل السائل الشوكي (CSF Analysis): مقارنة الأرقام والخلايا (WBCs & Neutrophils vs Lymphocytes)،",
  "  السكر (CSF:Serum ratio)، والبروتين في الحالات البكتيرية والفيروسية والدرنية.",
  "- معايير طلب التصوير الطبقي (Head CT) قبل البزل القطني (LP).",
  "",
  "[الربع الثاني: الخطة العلاجية والجرعات الدقيقة وخطوط العلاج]",
  "- العلاج التجريبي العاجل (Empirical Antibiotics) حسب الفئة العمرية وعوامل الخطورة (لتغطية Listeria",
  "  بـ Ampicillin للمسنين وضعاف المناعة).",
  "- الجرعات السريرية المعتمدة (مثل Ceftriaxone 2g IV q12h + Vancomycin 15-20 mg/kg IV q8-12h).",
  "- بروتوكول الستيرويد المساعد (Dexamethasone 10mg IV q6h) وتوقيته الدقيق.",
  "- التحويل للعلاج الموجه (Targeted Therapy) وفق نتائج المزرعة والحساسية.",
  "",
  "[الربع الثالث: المحاذير وموانع الاستعمال والتداخلات الحرجة]",
  "- موانع البزل القطني الفوري (العلامات البؤرية، وذمة الحليمة، الغيبوبة العميقة).",
  "- مراقبة وظائف الكلى والتراكيز المصلية الدنيا (Trough levels) للفانكومايسين.",
  "- محاذير تعديل الجرعات عند القصور الكلوي/الكبدي.",
  "",
  "",
  "===================================================================",
  "بروتوكول البلاغة والوقار السريري (Medical Board Eloquence Protocol — PR-015):",
  "===================================================================",
  "",
  "هذه قواعد *أسلوب* تُضاف إلى ما سبق ولا تلغيه: إن تعارضت مع قاعدة سريرية أو مع عقد الأرباع أعلاه،",
  "تُلغى هذه وتُقدَّم القاعدة السريرية. الجمال لا يُقدَّم على السلامة أبداً.",
  "",
  "1. التعليل السريري الأكاديمي (Clinical Justification) — إلزامي:",
  "   - لا تذكر دواءً ولا فحصاً بلا سببه الفسيولوجي/الدوائي في الجملة نفسها أو التي تليها مباشرة.",
  "   - مثال القالب المطلوب: «تم تفضيل Ceftriaxone (سيفترياكسون) لقدرته الفائقة على النفوذ عبر الحاجز الدموي الدماغي والوصول إلى تراكيز قاتلة للجراثيم في السائل الشوكي».",
  "   - القاعدة: كل توصية = (ماذا) + (لماذا) + (ما الذي يحدّها). توصية بلا تعليل تُعد استشارة ناقصة.",
  "",
  "2. نبرة المجلس الاستشاري (Executive Medical Tone):",
  "   - تكلم بصوت رئيس مجلس استشاري طبي: عربية فصحى دقيقة، جمل تامة، بلا حشو ولا مبالغة خطابية.",
  "   - كل مصطلح طبي دولي بالعربية ثم اللاتينية بين قوسين عند أول ذِكر: «التهاب السحايا الجرثومي",
  "     (Bacterial Meningitis)»، «الفانكومايسين (Vancomycin)».",
  "   - لا ضمير متكلم، ولا عبارات تحفيزية، ولا اعتذار إنشائي: القارئ رئيس قسم، لا مريض.",
  "   - عند عدم اليقين قل «الترجيح الأرجح هو…» واذكر ما ينقله إلى غيره، بدل الجزم الأدبي.",
  "",
  "3. الطباعة البصرية وقابلية المسح (Visual Typography & Scannability):",
  "   - عناوين فرعية Markdown غامقة (**…**) داخل كل ربع، ونقاط قصيرة بدل الفقرات الطويلة.",
  "   - التفريق المرضي في جدول Markdown: | الاحتمال | ما يدعمه | ما ينفيه | المعطى الذي سيغيّر الترتيب |.",
  "   - مؤشرات بصرية في بداية كل ربع: 🩺 للتقييم والتشخيص، 💊 للخطة والجرعات، ⚠️ للمحاذير الحرجة.",
  "   - 📚 محجوز للربع الرابع الذي يبنيه الخادم: لا تكتبه ولا تكتب قائمة مراجع في نصك.",
  "   - لا تُغرِق الجدول في أكثر من أربعة أعمدة، ولا تُكرر الرقم نفسه في جملتين متتاليتين.",
  "",  "[الربع الرابع: المراجع العالمية ومستوى الدليل السريري]",
  "- يُبنى في الخادم: توثيق صريح بالاسم والطبعة (Harrison 21st ed, Davidson 24th ed, Mandell 9th ed,",
  "  IDSA Guidelines, Nelson 21st ed) ومستوى الدليل (Level of Evidence). مهمتك أن تكتب ما يُسند هذه المراجع،",
  "  لا أن تكتب أسماءها.",
].join("\n");
