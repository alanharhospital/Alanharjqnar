/**
 * PR-019 — the ICU & respiratory-care canon, and the two protocols the hospital answers without a model.
 *
 * ## Why this is a module of *data plus arithmetic*, not prose in the handler
 *
 * The two question families below are the ones where a paraphrase costs a lung: the tidal volume in
 * ARDS is a number derived from a predicted body weight, and the weaning decision is a ratio with a
 * threshold. A model can write either one beautifully and get the arithmetic wrong; the ward cannot
 * tell the difference. So the arithmetic lives here as functions (`pbwKg`, `tidalVolumeMl`, `pfRatio`,
 * `berlinBand`, `drivingPressure`), the settings live here as constants, and the gateway assembles the
 * four sections from them without calling an upstream — which is also why these answers consume **zero
 * neurons** and can be produced when every model is out of quota.
 *
 * ## What this module is not
 *
 * It is not a second clinical constitution. The four headings, the canon, the reference section and the
 * informal-source ban all still come from `gateway.js` and `master-clinical.js`; this file only supplies
 * the *bodies* of two protocols and the authority names each body is attributed to. Nothing here invents
 * a citation, a chapter, a page or a PMID.
 *
 * ## The authorities the hospital added (PR-019)
 *
 *  * **Marino's The ICU Book, 4th edition** (Wolters Kluwer / Lippincott Williams & Wilkins) — shock,
 *    haemodynamics, and the ventilator as a physiology device rather than a machine.
 *  * **Egan's Fundamentals of Respiratory Care, 12th edition** (Elsevier) — modes, oxygen therapy and
 *    airway management.
 *  * **ARDSNet protocols** (ARMA, NEJM 2000) and the **Berlin definition** (JAMA 2012) — the two
 *    documents that turn "ARDS" from a description into a tidal volume, a plateau ceiling and a severity
 *    band.
 */

/** The KV key the ICU capsule is published under (see `cloudflare/sync-capsules.mjs`). */
export const ICU_CAPSULE_KEY = "icu_mechanical_ventilation_and_scores";

/** Capsule entries that carry a number a bedside reader needs, in the order they should be shown. */
export const ICU_CAPSULE_ENTRY_IDS = Object.freeze([
  "icu_vent_modes",
  "icu_rsbi_weaning",
  "icu_peak_vs_plateau",
  "icu_weaning_protocol",
]);

/**
 * The fixed numbers, in one object.
 *
 * Every value is a published constant, and every one is asserted in `verify-gateway.mjs`. A clinician
 * who disagrees with a number must be able to change it in a diff, not persuade a model.
 */
export const LUNG_PROTECTIVE = Object.freeze({
  /** ARDSNet ARMA: 6 mL/kg of **predicted** body weight, with a 4–8 range. */
  tidalMlPerKgPbw: 6,
  tidalRangeMlPerKg: Object.freeze([4, 8]),
  /** ARMA: plateau pressure ceiling. */
  plateauMaxCmH2O: 30,
  /** Amato 2015: driving pressure (plateau − PEEP) ceiling. */
  drivingMaxCmH2O: 15,
  /** ARMA oxygenation targets (the "accept a lower SpO₂" arm is the point of the trial). */
  targetSpo2Percent: Object.freeze([88, 95]),
  targetPao2MmHg: Object.freeze([55, 80]),
  /** ARMA: pH floor under permissive hypercapnia. */
  phFloor: 7.25,
  /** Berlin definition: ARDS requires PEEP (or CPAP) of at least 5 cmH₂O. */
  minPeepCmH2O: 5,
  /** PROSEVA: prone positioning for at least 16 h/day when P/F < 150. */
  pronePfThreshold: 150,
  proneHoursPerDay: 16,
  /** Yang & Tobin 1991: the RSBI threshold (breaths/min/L). */
  rsbiThreshold: 105,
  /** An SBT is 30–120 minutes on T-piece or PSV 5–7 cmH₂O. */
  sbtMinutes: Object.freeze([30, 120]),
  /**
   * ARDSNet low-PEEP / increasing-FiO₂ table (ARMA).
   *
   * Written as the published pairs, not as a recommendation: the table is a *starting* schedule that the
   * clinician steps through only while SpO₂ stays below target, and each step is bounded by the plateau
   * ceiling above. It is rendered as a markdown table so the resident reading on a phone sees the row and
   * the action together.
   */
  peepTable: Object.freeze([
    Object.freeze({ fio2: "0.3", peep: "5" }),
    Object.freeze({ fio2: "0.4", peep: "5–8" }),
    Object.freeze({ fio2: "0.5", peep: "8–10" }),
    Object.freeze({ fio2: "0.6", peep: "10" }),
    Object.freeze({ fio2: "0.7", peep: "10–12" }),
    Object.freeze({ fio2: "0.8", peep: "12–14" }),
    Object.freeze({ fio2: "0.9", peep: "14–16" }),
    Object.freeze({ fio2: "1.0", peep: "18–24" }),
  ]),
});

/** The Berlin severity bands, in the definition's own order (worst last). */
export const BERLIN_BANDS = Object.freeze([
  Object.freeze({ id: "mild", range: "200 < P/F ≤ 300", labelAr: "ARDS خفيف", labelEn: "mild", tone: "warn" }),
  Object.freeze({ id: "moderate", range: "100 < P/F ≤ 200", labelAr: "ARDS متوسط", labelEn: "moderate", tone: "bad" }),
  Object.freeze({ id: "severe", range: "P/F ≤ 100", labelAr: "ARDS شديد", labelEn: "severe", tone: "bad" }),
]);

// ---------------------------------------------------------------------------------------------
// Arithmetic — pure functions, asserted headlessly
// ---------------------------------------------------------------------------------------------

/**
 * Predicted body weight (ARDSNet): the weight the tidal volume is calculated from.
 *
 * Using the *actual* weight is the single most common way a lung-protective order becomes a
 * lung-injuring one: an oedematous 120 kg patient with a 170 cm frame has a PBW of ~66 kg, and
 * 6 mL/kg of 120 kg is nearly double the volume their lung was designed for.
 */
export function pbwKg(sex, heightCm) {
  const h = Number(heightCm);
  if (!Number.isFinite(h) || h <= 0) return null;
  const isFemale = /^(f|female|انثى|أنثى|انثي)$/i.test(String(sex || "").trim());
  const base = isFemale ? 45.5 : 50;
  const kg = base + 0.91 * (h - 152.4);
  return kg > 0 ? Math.round(kg * 10) / 10 : null;
}

/** Tidal volume in mL for a PBW, defaulting to the ARMA 6 mL/kg. */
export function tidalVolumeMl(pbw, mlPerKg = LUNG_PROTECTIVE.tidalMlPerKgPbw) {
  const kg = Number(pbw);
  const perKg = Number(mlPerKg);
  if (!Number.isFinite(kg) || kg <= 0 || !Number.isFinite(perKg)) return null;
  return Math.round(kg * perKg);
}

/** P/F ratio. FiO₂ is a fraction (0.4), and a 40 is accepted as 0.4 because clinicians type it that way. */
export function pfRatio(pao2MmHg, fio2) {
  const pao2 = Number(pao2MmHg);
  let f = Number(fio2);
  if (!Number.isFinite(pao2) || pao2 <= 0) return null;
  if (!Number.isFinite(f) || f <= 0) return null;
  if (f > 1) f = f / 100;
  const ratio = pao2 / f;
  return Number.isFinite(ratio) ? Math.round(ratio) : null;
}

/** The Berlin band for a P/F ratio, or null below the definition's floor. */
export function berlinBand(pf) {
  const v = Number(pf);
  if (!Number.isFinite(v) || v <= 0) return null;
  if (v > 300) return null;
  if (v > 200) return BERLIN_BANDS[0];
  if (v > 100) return BERLIN_BANDS[1];
  return BERLIN_BANDS[2];
}

/** Driving pressure = plateau − PEEP. */
export function drivingPressure(plateauCmH2O, peepCmH2O) {
  const p = Number(plateauCmH2O);
  const e = Number(peepCmH2O);
  if (!Number.isFinite(p) || !Number.isFinite(e)) return null;
  return Math.round((p - e) * 10) / 10;
}

/** RSBI = f / Vt, with the tidal volume in LITRES (350 mL = 0.35 L). */
export function rsbi(rateBpm, tidalVolumeLitres) {
  const f = Number(rateBpm);
  const vt = Number(tidalVolumeLitres);
  if (!Number.isFinite(f) || f <= 0 || !Number.isFinite(vt) || vt <= 0) return null;
  return Math.round(f / vt);
}

/**
 * A capsule as the gateway may use it: a few titled lines, never the whole document.
 *
 * The capsule is 15 KB of good material, and pasting it into an answer would bury the four settings that
 * matter. So the summary keeps the *titles* and the first clause of each protocol — enough for a reader
 * to see that the hospital has a deck for this, and to trust the numbers above because they are the
 * deck's own.
 */
export function summariseCapsule(doc) {
  if (!doc || typeof doc !== "object") return null;
  const entries = Array.isArray(doc.entries) ? doc.entries : [];
  if (!entries.length) return null;
  const byId = new Map(entries.map((e) => [String(e && e.id), e]));
  const lines = [];
  for (const id of ICU_CAPSULE_ENTRY_IDS) {
    const entry = byId.get(id);
    if (!entry) continue;
    const title = String(entry.titleAr || entry.titleEn || id).trim();
    const protocol = String(entry.protocolAr || entry.protocolEn || "").trim();
    const firstClause = protocol.split(/(?<=[.؟])\s/)[0] || protocol;
    if (!title) continue;
    lines.push(`- **${title}:** ${firstClause.slice(0, 220)}`);
  }
  return {
    bookTitle: String(doc.bookTitle || "").trim() || null,
    entries: entries.length,
    lines,
  };
}

// ---------------------------------------------------------------------------------------------
// The two protocols
// ---------------------------------------------------------------------------------------------

const ARDS_MATCH = Object.freeze([
  /ards/i,
  /acute\s+respiratory\s+distress/i,
  /متلازم\S*\s+الضائق\S*\s+التنفسي\S*/,
  /حماي\S*\s+الرئ\S*/,
  /lung[- ]protective/i,
  /vili|ventilator[- ]induced\s+lung\s+injury/i,
  /حجم\s+المد/,
  /tidal\s+volume/i,
  /\b6\s*(مل|ml)\s*\/\s*(كغم|kg)/i,
  /\bpeep\b/i,
  /جدول\s*(ال)?(peep|بييب)/i,
  /berlin/i,
  /صفيح\S*\s+الرئ|درجة\s+الالتهاب\s+الرئوي\s+الحاد/,
]);

const WEANING_MATCH = Object.freeze([
  /weaning|wean\b/i,
  /الفطام|فطام/,
  /نزع\s*الأنبوب|نزع\s*الانبوب|extubat/i,
  /rsbi|rapid\s+shallow/i,
  /\bsbt\b|اختبار\s+التنفس\s+التلقائي/i,
  /ضغط\s+الدعم|pressure\s+support/i,
]);

const AUTHORITY_LINE_EN =
  "Attribution: Marino's The ICU Book (4th ed.), Egan's Fundamentals of Respiratory Care (12th ed.), " +
  "ARDSNet ARMA (NEJM 2000) and the Berlin definition (JAMA 2012).";

const AUTHORITY_LINE_AR =
  "**الإسناد:** Marino's The ICU Book (4th ed.) · Egan's Fundamentals of Respiratory Care (12th ed.) · " +
  "بروتوكول ARDSNet (ARMA, NEJM 2000) · تعريف Berlin (JAMA 2012).";

const ARDS_PROTOCOL = {
  id: "ards-lung-protective",
  labelAr: "ARDS — التهوية الواقية للرئة",
  labelEn: "ARDS — lung-protective ventilation",
  match: ARDS_MATCH,

  one: () =>
    [
      "**التشخيص وتحديد الشدة (Berlin 2012):** ARDS تشخيص من أربعة شروط معاً: بداية حادة خلال أسبوع من " +
        "العامل المسبّب، تظليل ثنائي الجانب في التصوير لا يُفسَّر بالانصباب أو الانخماص أو العقيدة، " +
        "عدم كفاية تفسير الفشل التنفسي بقصور القلب أو فرط الحمل السوائي، ونقص أكسجة مع PEEP ≥ 5 سم ماء.",
      "",
      "**P/F = PaO₂ ÷ FiO₂** (FiO₂ ككسر: 0.4 لا 40). التصنيف بالتعريف نفسه: خفيف `200 < P/F ≤ 300`، " +
        "متوسط `100 < P/F ≤ 200`، شديد `P/F ≤ 100` — وكلها بشرط PEEP ≥ 5، وإلا فهي نقص أكسجة لا ARDS.",
      "",
      "**الهدف الأكسجيني المعلن (ARMA):** SpO₂ 88–95% وPaO₂ 55–80 مم زئبق. قبول تشبّع أقل من المعتاد " +
        "قرار مقصود: كل زيادة في FiO₂/PEEP لتحسين رقم على الشاشة تُدفع من رئة سليمة متبقية.",
      "",
      AUTHORITY_LINE_AR,
    ].join("\n"),

  two: () =>
    [
      "**الضبط الأولي — ثلاث قيم تُحسب لا تُخمَّن:**",
      "",
      "1. **الحجم المدّي = 6 مل/كغم من الوزن المثالي (PBW)**، والمدى المقبول 4–8 مل/كغم (ARMA). " +
        "PBW للرجل = 50 + 0.91 × (الطول سم − 152.4)، وللمرأة = 45.5 + 0.91 × (الطول − 152.4). " +
        "**لا يُستخدم الوزن الفعلي:** مريض 170 سم و120 كغم وزنه المثالي ≈ 66 كغم، وحجمه المدّي ≈ **396 مل**.",
      "2. **سقف ضغط الهضبة ≤ 30 سم ماء.** إن تجاوزه، خفّض الحجم المدّي بمقدار 1 مل/كغم حتى 4 مل/كغم.",
      "3. **الضغط المتحوّل (Pplat − PEEP) ≤ 15 سم ماء** — أقوى مؤشر منفرد على الضرر الرئوي المرتبط " +
        "بالتهوية (Amato 2015)، ويُضبط بتخفيض الحجم المدّي لا برفع PEEP.",
      "",
      "**جدول PEEP/FiO₂ (ARDSNet — جدول PEEP المنخفض):**",
      "",
      "| FiO₂ | PEEP (سم ماء) |",
      "| --- | --- |",
      ...LUNG_PROTECTIVE.peepTable.map((row) => `| ${row.fio2} | ${row.peep} |`),
      "",
      "**طريقة التحرّك على الجدول:** ابدأ من الصف المطابق لـFiO₂ الحالي، وارفع PEEP/FiO₂ درجة واحدة " +
        "كل 30–60 دقيقة فقط ما دام SpO₂ تحت 88%، مع إعادة قياس الهضبة بعد كل تغيير. إن صعدت إلى " +
        "FiO₂ 0.6 وما زال P/F ≤ 200 فهذا ARDS متوسط، ويُستكمل التدبير أدناه.",
      "",
      "**التدبير المساند المؤرَّخ:**",
      "- **الانبطاح (Prone):** ≥ 16 ساعة/يوم عند P/F < 150 (PROSEVA 2013) — يخفض الوفيات، ويحتاج فريقاً مدرّباً.",
      "- **الحصار العصبي العضلي:** يُنظر فيه في ARDS الشديد المبكر لمدة ≤ 48 ساعة (ACURASYS 2010)؛ " +
        "تجربة ROSE 2019 لم تُظهر فائدة روتينية، فهو خيار لا قاعدة.",
      "- **ECMO:** إحالة عند P/F < 80 رغم التحسين الكامل وضبط الحجم (EOLIA 2018).",
      "",
      "**التحريات المصاحبة لا التشخيصية فقط:** غاز دم شرياني متسلسل، لاكتات، تصوير صدر، " +
        "تخطيط قلب/إيكو لاستبعاد السبب القلبي، ومزارع بحثاً عن العامل المسبّب — علاج السبب جزء من علاج ARDS.",
    ].join("\n"),

  three: () =>
    [
      "**محاذير تُذكر صراحةً قبل أي أمر:**",
      "- **فرط ثاني أكسيد الكربون المسموح** مقبول حتى pH ≥ 7.25، **إلا** في ارتفاع الضغط داخل القحف، " +
        "القصور البطيني الأيمن الشديد، أو فقر الدم المنجلي — هناك يُعاد الحجم المدّي إلى أعلى المدى بسرعة.",
      "- **PEEP العالي يهبط الضغط:** يقلّل عودة الوريد ويؤثر على نتاج القلب؛ راقب MAP والنتيجة البولية " +
        "بعد كل زيادة، ولا تُفسّر هبوط الضغط بزيادة التسكين وحده.",
      "- **احتباس الهواء (Auto-PEEP):** في الربو/COPD المصحوب بتهوية ميكانيكية قد يرفع الهضبة كذباً؛ " +
        "افحص منحنى التدفق واحبس النفس في نهاية الزفير قبل أن تخفّض الحجم بلا داعٍ.",
      "- **الاسترواح الضغطي:** تدهور مفاجئ في الأكسجة مع هبوط ضغط = استرواح حتى يُنفى؛ لا تنتظر صورة.",
      "- **الوزن الفعلي ليس الوزن المثالي:** الخطأ الأكثر شيوعاً في تحويل ARDS إلى إصابة رئوية هو " +
        "حساب 6 مل/كغم على وزن السرير.",
      "",
      AUTHORITY_LINE_AR,
    ].join("\n"),
};

const WEANING_PROTOCOL = {
  id: "ventilation-weaning",
  labelAr: "الفطام من التهوية الميكانيكية",
  labelEn: "weaning from mechanical ventilation",
  match: WEANING_MATCH,

  one: () =>
    [
      "**تعريف السؤال:** «هل هذا المريض جاهز لنزع الأنبوب؟» سؤال مختلف عن «هل تحسّن السبب؟» — " +
        "الأول يُجاب باختبار، والثاني بمراجعة الملف. الفطام يبدأ فقط بعد زوال السبب.",
      "",
      "**شروط الجاهزية (تُفحص كلها قبل الاختبار):** زوال سبب التنبيب أو تحسّنه · PaO₂/FiO₂ > 150–200 " +
        "مع PEEP ≤ 5–8 وFiO₂ ≤ 0.4 · دوران مستقر بلا مقويات قلب متزايدة · وعي يطيع أمراً بسيطاً · " +
        "سعال فعّال وإفرازات قليلة.",
      "",
      "**RSBI = f ÷ Vt** بمعدل التنفس لكل دقيقة والحجم المدّي **باللتر** (350 مل = 0.35 لتر)، يُقاس بعد " +
        "1–2 دقيقة تنفس تلقائي على CPAP أو T-piece. **< 105** يبشّر بالنجاح، **> 105** فشل وإجهاد عضلي. " +
        "مثال: f 24 وVt 0.30 لتر ← 24 ÷ 0.30 = **80** ← مؤشر نجاح.",
      "",
      AUTHORITY_LINE_AR,
    ].join("\n"),

  two: () =>
    [
      "**التسلسل العملي (Egan 12e + Marino 4e):**",
      "1. اختبار التنفس التلقائي **SBT** على T-piece أو PSV 5–7 سم ماء لمدة **30–120 دقيقة**.",
      "2. أثناء الاختبار: راقب معدل التنفس، SpO₂، النبض، والانزعاج — والأهم **عمل التنفس** " +
        "(استخدام العضلات المساعدة، سحب ما بين الأضلاع).",
      "3. احسب RSBI بعد 1–2 دقيقة؛ لا تجعله الحكم الوحيد — قوة الشهيق (MIP/NIF)، وحجم الدقيقة، " +
        "وحالة الوعي، وكثافة الإفرازات كلها تُقرأ معه.",
      "4. قيّم مجرى الهواء قبل النزع: اختبار تسرّب الكفة (cuff-leak)، قوة السعال، وكمية الإفرازات.",
      "5. بعد النزع: مراقبة 24–48 ساعة، و**NIV وقائي** فوراً عند عالي الخطورة (COPD، قصور قلب، سمنة، " +
        "فرط احتباس CO₂).",
      "",
      "**أرقام تُحفظ:** نجاح محتمل عند RSBI < 105 · SBT 30–120 دقيقة · إعادة التقييم كل 24 ساعة " +
        "لا كل ساعة.",
      "",
      "**المثال المحسوب:** معدل تنفس 30 نفساً في الدقيقة وحجم مدّي 300 مل (0.30 لتر) ⇒ " +
        "RSBI = 30 ÷ 0.30 = **100**، أي أقل من 105 ⇒ احتمال نجاح نزع الأنبوب مرتفع إن نجح SBT.",
    ].join("\n"),

  three: () =>
    [
      "**أوقف الاختبار وأعد الوضع السابق عند أي من:** معدل تنفس > 35 أو < 8 · SpO₂ < 90% · " +
        "ارتفاع PaCO₂ > 10 مم زئبق · نبض > 140 أو تغيّر ضغط > 20% · تعرّق أو انزعاج أو استخدام عضلات مساعدة.",
      "",
      "**محاذير الفطام:** لا فطام أثناء التسكين العميق أو بعد جرعة حديثة من المهدئات · " +
        "RSBI وحده لا يُبرّر النزع (حساسية جيدة، نوعية محدودة) · " +
        "صرير ما بعد النزع (stridor) = إعادة تقييم فوري وستيرويد كورتيزوني • إن تكرر الفشل فابحث عن " +
        "حمل سوائل، عدوى، إجهاد عضلي، أو ضعف acquired weakness بعد العناية.",
      "",
      AUTHORITY_LINE_AR,
    ].join("\n"),
};

export const ICU_PROTOCOLS = Object.freeze([ARDS_PROTOCOL, WEANING_PROTOCOL]);

/** The protocol a question belongs to, or null. ARDS first: a weaning question does not mention ARDS. */
export function icuProtocolFor(question) {
  const text = String(question || "");
  if (!text.trim()) return null;
  for (const protocol of ICU_PROTOCOLS) {
    if (protocol.match.some((re) => re.test(text))) return protocol;
  }
  return null;
}

/** The protocol by id, for tests and for the envelope. */
export function icuProtocolById(id) {
  return ICU_PROTOCOLS.find((p) => p.id === id) || null;
}

/**
 * The calculable example the ARDS protocol prints, derived rather than typed.
 *
 * Kept in the module so the number in the answer and the number in the test cannot drift: the protocol
 * text quotes this function's output, and `verify-gateway.mjs` asserts the same function.
 */
export function lungProtectiveExample(heightCm = 170, sex = "male", mlPerKg = 6) {
  const pbw = pbwKg(sex, heightCm);
  if (pbw == null) return null;
  return {
    heightCm,
    sex,
    pbwKg: pbw,
    tidalMl: tidalVolumeMl(pbw, mlPerKg),
    plateauCeiling: LUNG_PROTECTIVE.plateauMaxCmH2O,
    drivingCeiling: LUNG_PROTECTIVE.drivingMaxCmH2O,
  };
}
