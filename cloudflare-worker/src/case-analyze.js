/**
 * PR-022 — the surgical & vision case engine: `POST /v1/case/analyze`.
 *
 * ## Why a second endpoint instead of another prompt on `/v1/chat/completions`
 *
 * `/v1/chat/completions` answers a *question* and returns prose in the four-section contract. A case
 * analyzer needs the opposite shape: a **case** goes in (text + one photograph + the app's own local
 * reading), and a **typed record** comes out — radiology findings, classification, plan, investigations,
 * references, differentials, missing priorities and live research links — because the app renders each of
 * those into a different tab. Asking a chat route for that means parsing prose for a record, which is how
 * a differential tab ends up empty.
 *
 * ## The three rules this module exists to enforce
 *
 * 1. **The server owns Section 4.** The model is forbidden to write citations or links (see
 *    [CASE_ANALYZE_SYSTEM_PROMPT]); `medicalReferences` is assembled here from the admissible canon —
 *    Campbell's 15th edition for orthopaedics plus the topic canon — and `activeResearchLinks` are only
 *    ever allowlisted `https` hosts, plus *labelled* live-search queries generated from deterministic
 *    templates. No PMID, DOI or chapter number is ever invented: a citation that cannot be checked is
 *    worse than none, which is the same rule the consultation route already lives by.
 * 2. **Capsules are data, not code.** [buildCasePrompt] takes whatever capsule text the caller read from
 *    KV as a string, so a new capsule (Campbell, a new WHO guideline, next year's AHA update) is grounded
 *    the moment it is seeded into the namespace — no APK release and no redeploy of this module.
 * 3. **Nothing here needs a runtime.** No binding, no `fetch`, no `Date.now()` in the shape of the record:
 *    the module runs identically in workerd and under `node`, which is what lets `verify-edge.mjs` assert
 *    the contract before a deploy.
 */

/** The route. Exported so the router, the client contract and the checks cannot disagree. */
export const CASE_ANALYZE_PATH = "/v1/case/analyze";

/**
 * The orthopaedic canon, as the hospital states it.
 *
 * The 3,986 figure is the protocol count the hospital named for this canon; it is quoted with the book so
 * a reviewer can see which edition (and which extent) an orthopaedic answer was held to.
 */
export const CAMPBELL_CANON = Object.freeze({
  label: "Campbell's Operative Orthopaedics",
  edition: "15th Edition",
  publisher: "Elsevier",
  protocols: 3986,
  id: "campbell-15",
});

/**
 * Campbell's section titles, matched against the case text.
 *
 * These are *section* names, not chapter numbers: a chapter number is the kind of detail a gateway can
 * only get wrong, while "General Principles of Fracture Treatment" is both checkable and useful. The map
 * is ordered from the most specific pattern to the most general so a distal radius fracture is filed under
 * the upper extremity rather than under trauma-in-general.
 */
export const CAMPBELL_CHAPTERS = Object.freeze([
  {
    id: "hand-wrist",
    title: "Campbell's 15th — Hand, Wrist and Forearm Injuries",
    keys: ["رسغ", "معصم", "كف", "أصابع", "wrist", "carpal", "scaphoid", "hand", "metacarpal", "phalan", "distal radius", "colles", "smith"],
  },
  {
    id: "lower-extremity",
    title: "Campbell's 15th — Fractures of the Lower Extremity",
    keys: ["فخذ", "فخذي", "ركبة", "ظنبوب", "شظية", "كاحل", "قدم", "femur", "femoral", "tibia", "fibula", "ankle", "talar", "calcane", "patella", "knee", "pilon"],
  },
  {
    id: "upper-extremity",
    title: "Campbell's 15th — Fractures of the Upper Extremity",
    keys: ["عضد", "كتف", "ترقوة", "لوح الكتف", "humer", "shoulder", "clavicle", "scapula", "olecranon", "radial head", "supracondylar"],
  },
  {
    id: "spine",
    title: "Campbell's 15th — Spine Injuries and Disorders",
    keys: ["عمود فقري", "فقرة", "فقرات", "عنق", "spine", "spinal", "vertebra", "cervical", "lumbar", "thoracolumbar", "disc"],
  },
  {
    id: "pelvis",
    title: "Campbell's 15th — Pelvic and Acetabular Fractures",
    keys: ["حوض", "حق", "pelvi", "acetabul", "sacrum", "iliac", "ramus"],
  },
  {
    id: "paediatric",
    title: "Campbell's 15th — Pediatric Orthopaedics",
    keys: ["طفل", "رضيع", "child", "pediatric", "paediatric", "physeal", "salter", "epiphys"],
  },
  {
    id: "infections",
    title: "Campbell's 15th — Orthopaedic Infections",
    keys: ["التهاب عظم", "osteomyelitis", "septic arthritis", "التهاب مفصل", "graft infection", "prosthe infection"],
  },
  {
    id: "principles",
    title: "Campbell's 15th — General Principles of Fracture Treatment",
    keys: ["كسر", "خلع", "fracture", "dislocat", "open fracture", "gustilo", "fixation", "osteosynth", "nonunion", "malunion"],
  },
]);

/** The eight keys the client parses. Order matters only for readability in the JSON. */
export const CASE_ANALYZE_FIELDS = Object.freeze([
  "radiologicalFindings",
  "clinicalAssessment",
  "treatmentPlan",
  "rationalizedInvestigations",
  "medicalReferences",
  "differentialDiagnoses",
  "missingPriorityItems",
  "activeResearchLinks",
]);

/**
 * The mandate. Deliberately *not* the consultation prompt: a case record is asked for differently.
 *
 * The four prohibitions that matter: no citations or links (the server builds them), no invented numbers,
 * no fracture line that is not on the image, and no differential list padded to look thorough. The JSON
 * shape is spelled out because a model that returns prose here costs the clinician four empty tabs.
 */
export const CASE_ANALYZE_SYSTEM_PROMPT = [
  "أنت 'المحرّك الجراحي والتشخيصي' لمستشفى الأنهار التخصصي: استشاري جراحة عظمية وتشخيص شعاعي، ومهمتك إخراج",
  "سجل حالة واحد منظم، لا محاضرة.",
  "",
  "قواعد إلزامية:",
  "1. الصورة مصدر الحقيقة: اذكر فقط ما تراه فيها. سطر كسر غير ظاهر لا يُوصف بأنه مرئي، والأرقام تُنقل",
  "   كما تُقرأ؛ وإن منعت الجودة قراءة قيمة فاكتب «الصورة غير كافية لقراءة …» بدل التخمين.",
  "2. لكل كسر تصنيفان: الوصفي (مفتوح/مغلق، مفصلي/خارج مفصلي، الإزاحة والتفتيت) و AO/OTA عند كفاية الصورة؛",
  "   وإن لم تكفِ فاكتب «AO/OTA غير قابل للتصنيف من هذه الصورة» ولا تُخمّن.",
  "3. لا تكتب مراجع ولا روابط ولا أرقام فصول ولا PMID/DOI: الخادم يبني قسم المراجع من مراجعه المعتمدة.",
  "4. لا تخترع دواءً أو جرعة أو عتاداً؛ واذكر الجرعة المرجعية بالوزن (mg/kg) مع التعديل الكلوي والمراقبة.",
  "5. كل فحص تطلبه يقابله موجودة تبرره. ALARA: اذكر البديل الأقل إشعاعاً، ولا تطلب غاز الدم أو التصوير",
  "   الصدري إلا بمحفّز موثّق (SpO2 < 92%، تنفس > 24، لاكتات ≥ 2، GCS < 8، أو موجودة صدرية بؤرية).",
  "6. المحاذير القاتلة تُذكر صراحة (مضاد التخثر مع نزف، موانع التثبيت الداخلي مع تلوث شديد، متلازمة الحيّز).",
  "7. فرّق بين ما في الصورة، وما في ورقة الحالة، وما هو غائب عن الاثنين — بلا دمج.",
  "8. أخرج JSON خاماً واحداً فقط بلا أي نص قبله أو بعده وبلا علامات markdown، بهذه المفاتيح حصراً:",
  '   {"radiologicalFindings":"...","clinicalAssessment":"...","treatmentPlan":"...",',
  '    "rationalizedInvestigations":"...","differentialDiagnoses":["..."],',
  '    "missingPriorityItems":[{"item":"...","priority":"URGENT|IMPORTANT|OPTIONAL"}]}',
  "   الحقول النصية تُكتب بالعربية إن كان سؤال الحالة عربياً، وتبقى أسماء الأدوية والتصنيفات باللاتينية.",
].join("\n");

/** Arabic/English label for a priority the model wrote, normalised to the three the app renders. */
export function normalisePriority(value) {
  const text = String(value || "").trim();
  const upper = text.toUpperCase();
  if (/URGENT|CRITICAL|EMERGENCY|EMERGENT|عاجل|حرج|طارئ|فوري/.test(upper) || /عاجل|حرج|طارئ|فوري/.test(text)) {
    return "URGENT";
  }
  if (/ESSENTIAL|IMPORTANT|مهم|أساسي|اساسي/.test(upper) || /مهم|أساسي|اساسي/.test(text)) return "IMPORTANT";
  if (/OPTIONAL|ROUTINE|اختياري|روتيني/.test(upper) || /اختياري|روتيني/.test(text)) return "OPTIONAL";
  return "OPTIONAL";
}

/**
 * Turns whatever the client sent as `caseData` into one bounded text block.
 *
 * A client may send an object (the Android app does), a string, or null. Objects are flattened rather
 * than `JSON.stringify`ed so the model reads `"chiefComplaint: ألم ورك"` instead of a wall of braces, and
 * the result is capped so a pathological payload cannot push the prompt past the route's budget.
 */
export function caseTextFrom(caseData, limit = 6000) {
  if (caseData == null) return "";
  if (typeof caseData === "string") return caseData.trim().slice(0, limit);
  if (typeof caseData !== "object") return String(caseData).slice(0, limit);
  const lines = [];
  const walk = (value, prefix, depth) => {
    if (depth > 3) return;
    if (value == null) return;
    if (Array.isArray(value)) {
      value.forEach((item, index) => walk(item, `${prefix}[${index}]`, depth + 1));
      return;
    }
    if (typeof value === "object") {
      for (const [key, inner] of Object.entries(value)) {
        walk(inner, prefix ? `${prefix}.${key}` : key, depth + 1);
      }
      return;
    }
    const text = String(value).trim();
    if (!text) return;
    const label = prefix.split(".").pop() || prefix;
    lines.push(`${label}: ${text}`);
  };
  walk(caseData, "", 0);
  return lines.join("\n").slice(0, limit);
}

/** The Campbell sections a case text touches, most specific first, capped at [limit]. */
export function campbellChaptersFor(caseText, limit = 3) {
  const hay = String(caseText || "").toLowerCase();
  if (!hay.trim()) return [];
  const hits = [];
  for (const chapter of CAMPBELL_CHAPTERS) {
    if (chapter.keys.some((key) => hay.includes(key.toLowerCase()))) {
      hits.push({ id: chapter.id, title: chapter.title });
      if (hits.length >= limit) break;
    }
  }
  return hits;
}

/**
 * Builds the model turn.
 *
 * The local vault context is *quoted*, not summarised: the client ran its own rules first (the symbiotic
 * rule — the external call may note what the vaults said, never replace them), and the model is asked to
 * reconcile the two explicitly, naming disagreements instead of silently preferring itself.
 */
export function buildCasePrompt({ caseText = "", isArabic = true, localVaultContext = "", capsuleBlock = "", limit = 12_000 } = {}) {
  const chapters = campbellChaptersFor(caseText);
  const parts = [];
  parts.push(
    isArabic
      ? "الحالة السريرية (نص الحالة، بعد إخفاء الهوية):"
      : "Clinical case (de-identified case text):"
  );
  parts.push(caseText.trim() || (isArabic ? "(لم يدخل الطبيب نصاً — اقرأ الصورة وحدها وقل ذلك)" : "(no case text entered — read the image alone and say so)"));

  if (chapters.length) {
    parts.push("");
    parts.push(
      isArabic
        ? `المرجع العظمي الملزم: ${CAMPBELL_CANON.label} — ${CAMPBELL_CANON.edition} (${CAMPBELL_CANON.protocols} بروتوكول).`
        : `Mandatory orthopaedic canon: ${CAMPBELL_CANON.label} — ${CAMPBELL_CANON.edition} (${CAMPBELL_CANON.protocols} protocols).`
    );
    parts.push(
      (isArabic ? "الأقسام ذات الصلة: " : "Relevant sections: ") + chapters.map((c) => c.title).join(" | ")
    );
  }

  const local = String(localVaultContext || "").trim();
  if (local) {
    parts.push("");
    parts.push(
      isArabic
        ? "قراءة التطبيق المحلية (خزائنه وقواعده وسلامة الأدوية) — لا تُلغِها، بل وافقها أو اذكر التعارض صراحة:"
        : "The app's own local reading (vaults, rules, drug safety) — do not discard it: agree with it, or name the disagreement."
    );
    parts.push(local.slice(0, 4000));
  }

  const capsules = String(capsuleBlock || "").trim();
  if (capsules) {
    parts.push("");
    parts.push(
      isArabic
        ? "كبسولات المستشفى النشطة المقتبسة من الخزنة (استشهد بمحتواها حيث ينطبق):"
        : "Active hospital capsules read from the vault (cite their content where it applies):"
    );
    parts.push(capsules.slice(0, 6000));
  }

  parts.push("");
  parts.push(
    isArabic
      ? "أخرج JSON خاماً واحداً بالمفاتيح الثمانية/السبعة المحددة في تعليمات النظام. لا تكتب أي مرجع أو رابط."
      : "Reply with one raw JSON object using the keys defined in the system instruction. Write no citations or links."
  );
  return parts.join("\n").slice(0, limit);
}

/**
 * Lifts one JSON object out of whatever the model wrote.
 *
 * Three shapes arrive in practice: a clean object, a fenced ```json block, and an object preceded by a
 * sentence of prose ("إليك النتيجة: {...}"). The scanner respects strings and escapes, so a `}` inside a
 * quoted finding — which a radiology sentence produces constantly — cannot truncate the record.
 */
export function parseCaseJson(raw) {
  const text = String(raw || "").replace(/\r\n/g, "\n").trim();
  if (!text) return null;
  const cleaned = text.replace(/^```(?:json)?/i, "").replace(/```$/i, "").trim();
  const direct = tryParse(cleaned);
  if (direct) return direct;

  const start = cleaned.indexOf("{");
  if (start < 0) return null;
  let depth = 0;
  let inString = false;
  let escaped = false;
  for (let i = start; i < cleaned.length; i += 1) {
    const ch = cleaned[i];
    if (inString) {
      if (escaped) escaped = false;
      else if (ch === "\\") escaped = true;
      else if (ch === '"') inString = false;
      continue;
    }
    if (ch === '"') {
      inString = true;
      continue;
    }
    if (ch === "{") depth += 1;
    else if (ch === "}") {
      depth -= 1;
      if (depth === 0) return tryParse(cleaned.slice(start, i + 1));
    }
  }
  return null;
}

function tryParse(candidate) {
  try {
    const value = JSON.parse(candidate);
    return value && typeof value === "object" && !Array.isArray(value) ? value : null;
  } catch {
    return null;
  }
}

/** A string field, coerced from an array or number the model may have used instead. */
function asText(value) {
  if (value == null) return "";
  if (typeof value === "string") return value.trim();
  if (Array.isArray(value)) return value.map(asText).filter(Boolean).join("\n").trim();
  if (typeof value === "object") return Object.values(value).map(asText).filter(Boolean).join("\n").trim();
  return String(value).trim();
}

function asList(value) {
  if (value == null) return [];
  if (Array.isArray(value)) return value.map(asText).filter(Boolean);
  const text = asText(value);
  if (!text) return [];
  return text
    .split(/\n|•|;/)
    .map((line) => line.replace(/^[-*\d.)\s]+/, "").trim())
    .filter(Boolean);
}

/**
 * The typed record, with every key present.
 *
 * `radiologicalFindings` is the one field with a documented empty state: when no image was attached, the
 * record says so in the reader's language instead of pretending a film was read. The rest are filled from
 * the model, and from the server's own canon where the model is prohibited (references) or silent.
 */
export function normaliseCasePayload(parsed, { isArabic = true, imageAttached = false, chapters = [], capsuleTitles = [] } = {}) {
  const source = parsed && typeof parsed === "object" ? parsed : {};
  const missing = isArabic ? "غير متوفر في المرجع المعتمد." : "Not available in the approved reference.";

  const findings = asText(source.radiologicalFindings);
  const differentials = asList(source.differentialDiagnoses);

  const priorities = Array.isArray(source.missingPriorityItems) ? source.missingPriorityItems : [];
  const missingPriorityItems = priorities
    .map((entry) => {
      if (typeof entry === "string") return { item: entry.trim(), priority: normalisePriority("") };
      return {
        item: asText(entry && (entry.item || entry.field || entry.name)),
        priority: normalisePriority(entry && (entry.priority || entry.level)),
      };
    })
    .filter((entry) => entry.item);

  return {
    // No image, no reading — even if the model wrote one.
    //
    // A model given only text will happily describe "a transverse fracture line" it never saw, and a
    // radiology field that is filled without a film is the single most dangerous sentence this record can
    // carry. What it derived from the text belongs in the assessment, which is where the model also put it.
    radiologicalFindings: imageAttached
      ? findings ||
        missing
      : isArabic
        ? "لا توجد صورة مرفقة بهذه الحالة — القراءة الشعاعية غير ممكنة."
        : "No image was attached to this case — no radiological reading is possible.",
    clinicalAssessment: asText(source.clinicalAssessment) || missing,
    treatmentPlan: asText(source.treatmentPlan) || missing,
    rationalizedInvestigations: asText(source.rationalizedInvestigations) || missing,
    medicalReferences: medicalReferencesBlock({ isArabic, chapters, capsuleTitles }),
    differentialDiagnoses: differentials,
    missingPriorityItems,
    activeResearchLinks: [],
  };
}

/**
 * Section 4, assembled by the server. Text only — the links travel in `activeResearchLinks`.
 *
 * Campbell is printed with its edition and extent whenever the case is orthopaedic, because "the canon"
 * without a name and an edition is not a reference a consultant can check.
 */
export function medicalReferencesBlock({ isArabic = true, chapters = [], capsuleTitles = [] } = {}) {
  const lines = [];
  if (chapters.length) {
    lines.push(
      isArabic
        ? `${CAMPBELL_CANON.label} — ${CAMPBELL_CANON.edition} (${CAMPBELL_CANON.publisher})، ${CAMPBELL_CANON.protocols} بروتوكولاً:`
        : `${CAMPBELL_CANON.label} — ${CAMPBELL_CANON.edition} (${CAMPBELL_CANON.publisher}), ${CAMPBELL_CANON.protocols} protocols:`
    );
    for (const chapter of chapters) lines.push(`- ${chapter.title}`);
  }
  for (const title of capsuleTitles) {
    if (title) lines.push(`- ${title}`);
  }
  if (!lines.length) {
    lines.push(
      isArabic
        ? "Harrison's Principles of Internal Medicine — 21st Edition؛ Davidson's — 24th Edition."
        : "Harrison's Principles of Internal Medicine — 21st Edition; Davidson's — 24th Edition."
    );
  }
  lines.push(
    isArabic
      ? "> لا يُولَّد أي PMID أو DOI أو رقم صفحة هنا: الاستشهادات أعلاه بالاسم والطبعة فقط، والروابط الحيّة تأتي من نطاقات معتمدة (PubMed / Europe PMC / DOI / WHO)."
      : "> No PMID, DOI or page number is generated here: the citations above are by name and edition, and live links come only from allowlisted hosts (PubMed / Europe PMC / DOI / WHO)."
  );
  return lines.join("\n");
}

/**
 * The hosts a research link may point at.
 *
 * An allowlist, not a blocklist: a model that writes `https://example.com/latest-study` looks cited and is
 * worthless, and one that writes a plausible-looking DOI that does not resolve costs the clinician more
 * than no link. Everything outside this list is dropped rather than shown with a caveat.
 */
export const RESEARCH_HOST_ALLOWLIST = Object.freeze([
  "pubmed.ncbi.nlm.nih.gov",
  "www.ncbi.nlm.nih.gov",
  "ncbi.nlm.nih.gov",
  "europepmc.org",
  "www.europepmc.org",
  "doi.org",
  "dx.doi.org",
  "www.cochranelibrary.com",
  "cochranelibrary.com",
  "www.who.int",
  "who.int",
  "www.nice.org.uk",
  "nice.org.uk",
  "www.nejm.org",
  "www.thelancet.com",
  "www.bmj.com",
  "jamanetwork.com",
  "www.orthobullets.com",
  "orthobullets.com",
  "www.aaos.org",
  "aaos.org",
]);

/** True when [url] is an `https` URL on an allowlisted host. */
export function isAllowedResearchUrl(url) {
  const text = String(url || "").trim();
  if (!/^https:\/\//i.test(text)) return false;
  let parsed;
  try {
    parsed = new URL(text);
  } catch {
    return false;
  }
  if (parsed.protocol !== "https:") return false;
  const host = parsed.hostname.toLowerCase();
  return RESEARCH_HOST_ALLOWLIST.includes(host);
}

/** A short, deterministic search phrase from the case text (never a claim about a paper). */
export function researchQueryFor(caseText) {
  const clean = String(caseText || "")
    // `caseTextFrom` writes "fieldLabel: value" lines; the label is a form key, not a clinical word, and a
    // PubMed query built from "chiefComplaint … age … sex" finds nothing.
    .replace(/^\s*[A-Za-z_][A-Za-z0-9_.\[\]]*\s*:\s*/gm, " ")
    .replace(/[\r\n]+/g, " ")
    .replace(/[^\p{L}\p{N}\s.'-]/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
  if (!clean) return "orthopaedic fracture management";
  const words = clean.split(" ").filter((word) => word.length > 1);
  return words.slice(0, 7).join(" ") || "orthopaedic fracture management";
}

/**
 * The links the clinician may tap.
 *
 * Two sources, in this order: the model's own links (kept only when allowlisted and `https`) and two
 * *labelled* live-search URLs built from the case's own words. The search links are honest by
 * construction — they say "a live search for this case", not "a study about this case" — and they are what
 * keeps the evidence section useful on a hospital network where the model returned no link at all.
 */
export function researchLinksFor({ caseText = "", modelLinks = [], isArabic = true, limit = 6 } = {}) {
  const out = [];
  const seen = new Set();
  const push = (title, url, source) => {
    const key = String(url || "").toLowerCase().replace(/\/+$/, "");
    if (!key || seen.has(key)) return;
    seen.add(key);
    out.push({ title: String(title || url).slice(0, 220), url, source });
  };

  for (const entry of Array.isArray(modelLinks) ? modelLinks : []) {
    const url = typeof entry === "string" ? entry : entry && (entry.url || entry.link);
    const title = typeof entry === "object" && entry ? entry.title || entry.label : "";
    if (isAllowedResearchUrl(url)) push(title, String(url).trim(), "model");
    if (out.length >= limit) break;
  }

  const query = researchQueryFor(caseText);
  const encoded = encodeURIComponent(query);
  if (out.length < limit) {
    push(
      isArabic ? `بحث حيّ في PubMed عن حالة: ${query}` : `Live PubMed search for: ${query}`,
      `https://pubmed.ncbi.nlm.nih.gov/?term=${encoded}`,
      "search"
    );
  }
  if (out.length < limit) {
    push(
      isArabic ? `بحث حيّ في Europe PMC عن حالة: ${query}` : `Live Europe PMC search for: ${query}`,
      `https://europepmc.org/search?query=${encoded}`,
      "search"
    );
  }
  return out.slice(0, limit);
}

/** What `/health` and the case route advertise. Pure constants — safe inside the sub-millisecond document. */
export function caseAnalyzeDocument(available = false) {
  return {
    path: CASE_ANALYZE_PATH,
    available: Boolean(available),
    contract: CASE_ANALYZE_FIELDS,
    canon: `${CAMPBELL_CANON.label} — ${CAMPBELL_CANON.edition}`,
    protocols: CAMPBELL_CANON.protocols,
    chapters: CAMPBELL_CHAPTERS.length,
    researchHosts: RESEARCH_HOST_ALLOWLIST.length,
    capsules: "kv-dynamic",
  };
}

// ---------------------------------------------------------------------------------------------
// Dynamic capsule ingestion
// ---------------------------------------------------------------------------------------------

/**
 * Specialty → the words a capsule key uses for it.
 *
 * This is the bridge between an Arabic case text and an English KV key
 * (`capsule_GUIDELINE_MALARIA_SEVERE_WHO_36048717`). It is a hint, not a filter: the real score is the
 * token overlap with the case text, and this map only adds weight when the engine's own specialty detector
 * has already said what kind of case this is.
 */
const SPECIALTY_CAPSULE_HINTS = Object.freeze({
  infectious: ["MALARIA", "SEPSIS", "DENGUE", "CHOLERA", "TETANUS", "RABIES", "MENINGITIS", "HIV", "TB"],
  critical: ["SEPSIS", "SHOCK", "ARDS", "VENTILAT", "ICU"],
  emergency: ["ANAPHYLAXIS", "ACLS", "STROKE", "POISON", "CARBON", "SNAKE", "PNEUMOTHORAX"],
  respiratory: ["ASTHMA", "COPD", "CROUP", "PNEUMOTHORAX", "GOLD", "GINA", "RESP"],
  renal: ["AKI", "KDIGO", "DIALYSIS"],
  paediatric: ["NEONATAL", "PEDIATRIC", "CROUP", "ASTHMA"],
  obgyn: ["PPH", "TAMPONADE", "ECLAMPSIA", "POSTPARTUM"],
  cardio: ["ACLS", "THROMBOTIC", "ACS"],
});

/** Latin words of a text, lowercased, long enough to mean something. */
function latinTokens(text) {
  return String(text || "")
    .toLowerCase()
    .split(/[^a-z0-9]+/)
    .filter((token) => token.length >= 4);
}

/** True when two tokens are the same word for matching purposes (`orthopaedic` / `orthopaedics`). */
function tokenMatches(a, b) {
  if (a === b) return true;
  if (a.length >= 6 && b.length >= 6) return a.startsWith(b.slice(0, 6)) && b.startsWith(a.slice(0, 6));
  return false;
}

/**
 * The score of one capsule key against the case. Exported for the contract tests.
 *
 * `keywords` is the canon dimension: when the case is orthopaedic, "campbell / orthopaedics / fracture" are
 * added, which is what lets a Campbell capsule seeded into KV be picked up by a case written entirely in
 * Arabic — the words of the key are English and the words of the case are not, and no token overlap would
 * ever connect them.
 */
export function capsuleKeyScore(key, caseText, specialty = null, keywords = []) {
  const keyTokens = latinTokens(key);
  const caseTokens = [...latinTokens(caseText), ...keywords.flatMap((word) => latinTokens(word))];
  let score = 0;
  for (const candidate of keyTokens) {
    if (caseTokens.some((token) => tokenMatches(candidate, token))) score += 2;
  }
  const hints = (specialty && SPECIALTY_CAPSULE_HINTS[specialty]) || [];
  const upper = String(key || "").toUpperCase();
  if (hints.some((hint) => upper.includes(hint))) score += 3;
  return score;
}

/** Flattens a capsule document into a bounded, readable excerpt. */
export function summariseCapsuleDocument(doc, { maxChars = 1200 } = {}) {
  if (!doc || typeof doc !== "object") return null;
  const title = String(doc.reference_title || doc.title || doc.capsule_id || "").trim();
  const evidence = String(doc.evidence_level || "").trim();
  const lines = [];
  const sections = doc.sections && typeof doc.sections === "object" ? doc.sections : null;
  if (sections) {
    for (const [name, value] of Object.entries(sections)) {
      const text = String(value || "").replace(/\s+/g, " ").trim();
      if (!text) continue;
      lines.push(`- ${name}: ${text.slice(0, 320)}`);
      if (lines.join("\n").length > maxChars) break;
    }
  } else if (typeof doc.text === "string") {
    lines.push(String(doc.text).replace(/\s+/g, " ").trim().slice(0, maxChars));
  } else if (Array.isArray(doc.lines)) {
    for (const line of doc.lines.slice(0, 12)) lines.push(`- ${String(line).slice(0, 240)}`);
  }
  if (!lines.length) return null;
  return { title: title || "hospital capsule", evidence, lines };
}

/**
 * Reads the capsules that actually belong to this case, from whatever is in the namespace.
 *
 * ## Why it lists the namespace instead of naming keys
 *
 * The hospital's capsule vault grows: a Campbell capsule, next quarter's AHA update, a new WHO guideline.
 * A route that named `ICU_CAPSULE_KEY` would ground every case on the one capsule it was written for and
 * silently ignore the rest. Listing lets the deployment carry new knowledge with **no APK release and no
 * code change** — the whole point of the capsule design, finally used from the case route.
 *
 * ## Why a zero score means no capsule
 *
 * An irrelevant capsule is not harmless: quoting dengue shock in a femoral fracture record teaches the
 * clinician to skip the evidence block. Only capsules that share a word with the case (or match its
 * specialty) are read, and if none do, the block is empty and the record says nothing it cannot support.
 */
export async function readDynamicCapsules(binding, caseText, { specialty = null, keywords = [], limit = 2, maxChars = 1200 } = {}) {
  const empty = { keys: [], titles: [], block: "" };
  if (!binding || typeof binding.get !== "function") return empty;
  let keys = [];
  if (typeof binding.list === "function") {
    try {
      const listed = await binding.list({ limit: 100 });
      const raw = listed && Array.isArray(listed.keys) ? listed.keys : [];
      keys = raw.map((entry) => (typeof entry === "string" ? entry : entry && entry.name)).filter(Boolean);
    } catch {
      keys = [];
    }
  }
  if (!keys.length) return empty;

  const scored = keys
    .map((key) => ({ key, score: capsuleKeyScore(key, caseText, specialty, keywords) }))
    .filter((entry) => entry.score > 0)
    .sort((a, b) => b.score - a.score)
    .slice(0, limit);
  if (!scored.length) return empty;

  const used = [];
  const titles = [];
  const blocks = [];
  for (const entry of scored) {
    let doc = null;
    try {
      const raw = await binding.get(entry.key);
      doc = raw ? (typeof raw === "string" ? JSON.parse(raw) : raw) : null;
    } catch {
      doc = null;
    }
    const summary = summariseCapsuleDocument(doc, { maxChars });
    if (!summary) continue;
    used.push(entry.key);
    titles.push(summary.evidence ? `${summary.title} (${summary.evidence})` : summary.title);
    blocks.push(
      [`[${summary.title}]${summary.evidence ? ` — ${summary.evidence}` : ""}`, ...summary.lines].join("\n")
    );
  }
  return { keys: used, titles, block: blocks.join("\n\n") };
}
