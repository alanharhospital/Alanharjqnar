// GENERATED FILE — do not edit by hand.
//
// The ICU capsule, compiled from
//   app/src/main/assets/clinical_knowledge/icu_mechanical_ventilation_and_scores.json
// by `scripts/sync_icu_capsule_bundle.py`. Its sha256 is recorded below and checked by that
// script's --check mode, by `verify-gateway.mjs`, and by `verification/autonomous_sync_check.py`:
// the APK and the gateway must cite one text, not two.
//
// It exists because KV is a network dependency at request time. The engine reads KV first and
// falls back to this object, so a cold, evicted or unseeded namespace costs the highlights but
// never the protocol.

export const ICU_CAPSULE_BUNDLE_SHA256 = "a07158eb6d1dc165273db1d951cf8ced1fc8a34d392a527517ea7eacc97ffb44";

export const ICU_CAPSULE_BUNDLE = {
  "_ingestionNote": "Weaning, ventilator modes/alarms and the nine directive scores. RSBI and the peak-vs-plateau rule are stored as protocol text so a retrieval hit carries the arithmetic, not a paraphrase.",
  "bookId": "icu_mechanical_ventilation_and_scores",
  "bookTitle": "Mechanical Ventilation, Weaning & Bedside Clinical Scores",
  "edition": "1",
  "entries": [
    {
      "chapterReference": "ICU — Weaning from mechanical ventilation",
      "evidenceCertainty": "ICU bedside evidence (textbook deck)",
      "id": "icu_rsbi_weaning",
      "investigationsAr": [
        "معدل التنفس",
        "الحجم المدّي باللتر",
        "قوة الشهيق NIF",
        "حجم الدقيقة",
        "غاز الدم أثناء التنفس التلقائي"
      ],
      "investigationsEn": [
        "f (breaths/min)",
        "Vt (litres)",
        "NIF/MIP",
        "Minute volume",
        "ABG on spontaneous breathing"
      ],
      "protocolAr": "RSBI = f / Vt، حيث f = معدل التنفس (نفس/دقيقة) وVt = الحجم المدّي باللتر (350 مل = 0.35 لتر)، ويُقاس بعد 1–2 دقيقة من التنفس التلقائي على CPAP أو T-piece. RSBI < 105 يبشّر بنجاح نزع الأنبوب، وRSBI > 105 يعني فشل الفطام وإجهاد عضلات التنفس. مثال: f 24 وVt 0.30 ← 24/0.30 = 80 ← اختبار تنفس تلقائي. يُقرأ مع قوة الشهيق وحجم الدقيقة وحالة الوعي والإفرازات.",
      "protocolEn": "RSBI = f / Vt, where f = respiratory rate (breaths/min) and Vt = tidal volume in LITRES (350 mL = 0.35 L), measured after 1–2 minutes of spontaneous breathing on CPAP or T-piece. RSBI < 105 breaths/min/L predicts extubation success; RSBI > 105 predicts weaning failure and respiratory-muscle fatigue. Example: f 24, Vt 0.30 L → 24 / 0.30 = 80 → proceed to SBT. Read alongside NIF/MIP, minute volume, conscious level and secretions.",
      "titleAr": "مؤشر التنفس السريع السطحي (RSBI) — التنبؤ بنجاح الفطام",
      "titleEn": "Rapid Shallow Breathing Index (RSBI) — weaning predictor",
      "topicKeys": [
        "RSBI",
        "rapid shallow breathing index",
        "weaning",
        "فطام",
        "نزع الأنبوب",
        "التنفس السريع السطحي",
        "extubation",
        "SBT"
      ]
    },
    {
      "chapterReference": "ICU — Invasive mechanical ventilation",
      "evidenceCertainty": "ICU bedside evidence (textbook deck)",
      "id": "icu_vent_modes",
      "protocolAr": "AC/VC: Vt 4–8 مل/كغم من الوزن المثالي، ومعدل احتياطي، وPEEP، وFiO2 — والهضبة ≤ 30 سم ماء والضغط المتحوّل ≤ 15. PC: ضغط شهيق فوق PEEP — والحجم المدّي متغيّر فراقب حجم الدقيقة. PSV: دعم 5–15 سم ماء — وضع الفطام لكن بلا معدل احتياطي كافٍ. SIMV: لم يعد مفضّلاً على PSV/اختبار التنفس التلقائي لأنه يزيد عمل التنفس. CPAP/PEEP: لا يقدّم أنفاساً ويكشف الحويصلات، وممنوع في هبوط الضغط غير المعالَج.",
      "protocolEn": "AC/VC: set Vt 4–8 mL/kg IBW, backup rate, PEEP, FiO2 — plateau must stay ≤ 30 cmH2O and driving pressure ≤ 15. PC: set inspiratory pressure above PEEP — tidal volume varies, watch minute volume. PSV: set support 5–15 cmH2O — the weaning mode, but it has no adequate backup rate. SIMV: historically used for weaning, no longer preferred over PSV/SBT because it adds work of breathing. CPAP/PEEP: no breaths delivered, keeps alveoli open; contraindicated in untreated hypotension.",
      "titleAr": "أوضاع التهوية الميكانيكية — التحكم بالحجم والضغط والدعم",
      "titleEn": "Mechanical ventilation modes — AC/VC, PC, PSV, SIMV, CPAP/PEEP",
      "topicKeys": [
        "ventilation modes",
        "AC/VC",
        "PC",
        "PSV",
        "SIMV",
        "CPAP",
        "PEEP",
        "تهوية ميكانيكية",
        "أوضاع التهوية",
        "فنتليتور",
        "تنفس صناعي"
      ]
    },
    {
      "chapterReference": "ICU — Ventilator alarms and troubleshooting",
      "evidenceCertainty": "ICU bedside evidence (textbook deck)",
      "id": "icu_peak_vs_plateau",
      "protocolAr": "قارن الذروة بالهضبة. ذروة مرتفعة وهضبة مرتفعة = مشكلة في الرئة (ARDS، وذمة، انتفاخ). ذروة مرتفعة وهضبة طبيعية = مشكلة في المقاومة أو الأنبوب (تشنّج قصبي، إفرازات، انثناء). التدبير: افصل المريض وأكْسجه يدوياً — إن تحسّن فالمشكلة في الأنبوب؛ اسحب الإفرازات، تحقق من الانثناء، ثم قيّم تشنجاً قصبياً أو استرواحاً صدرياً.",
      "protocolEn": "Compare peak with plateau. High peak AND high plateau = a lung problem (ARDS, oedema, hyperinflation). High peak with a NORMAL plateau = a resistance or tube problem (bronchospasm, secretions, kinked tube). Action: disconnect and bag the patient — if it improves, the problem is the tube; suction, check for kinking, then assess bronchospasm or pneumothorax.",
      "titleAr": "إنذار الضغط العالي — التفريق بين ضغط الذروة وضغط الهضبة",
      "titleEn": "High peak pressure — peak versus plateau differentiation",
      "topicKeys": [
        "high peak pressure",
        "plateau pressure",
        "peak pressure",
        "ضغط الذروة",
        "ضغط الهضبة",
        "إنذار الضغط العالي",
        "ventilator alarm",
        "barotrauma"
      ]
    },
    {
      "chapterReference": "ICU — Liberation from mechanical ventilation",
      "evidenceCertainty": "ICU bedside evidence (textbook deck)",
      "id": "icu_weaning_protocol",
      "protocolAr": "الجاهزية: زوال السبب، PaO2/FiO2 > 150–200 على PEEP ≤ 5–8 وFiO2 ≤ 0.4، دوران مستقر بلا دعم متزايد، وعي وإطاعة أوامر وسعال فعّال. اختبار تنفس تلقائي 30–120 دقيقة على T-piece أو PSV 5–7، ويُحسب RSBI بعد 1–2 دقيقة. الفشل: تنفس > 35، SpO2 < 90%، ارتفاع PaCO2 > 10 مم زئبق، نبض > 140، تغيّر ضغط > 20%، تعرّق أو عضلات مساعدة.",
      "protocolEn": "Readiness: cause resolved, PaO2/FiO2 > 150–200 on PEEP ≤ 5–8 and FiO2 ≤ 0.4, stable haemodynamics off escalating support, awake and obeying commands with effective cough. SBT 30–120 min on T-piece or PSV 5–7; compute RSBI after 1–2 min. Failure: RR > 35, SpO2 < 90%, PaCO2 rise > 10 mmHg, HR > 140, BP change > 20%, diaphoresis or accessory muscle use.",
      "titleAr": "الفطام ونزع الأنبوب — شروط الجاهزية وعلامات الفشل",
      "titleEn": "Weaning and extubation — readiness criteria and failure signs",
      "topicKeys": [
        "weaning protocol",
        "SBT",
        "extubation criteria",
        "فطام",
        "نزع الأنبوب",
        "اختبار التنفس التلقائي",
        "weaning failure"
      ]
    },
    {
      "chapterReference": "ICU / Emergency — Neurological assessment",
      "evidenceCertainty": "Textbook deck",
      "id": "icu_gcs",
      "protocolAr": "GCS = E (1–4) + V (1–5) + M (1–6)، من 3 إلى 15. يُسجَّل ثلاثة أرقام (E4V5M6). في التنبيب يُسجَّل V1 صراحةً. 13–15 خفيف، 9–12 متوسط، و≤ 8 شديد — أمّن مجرى الهواء وفكّر بضمان العمود الفقري العنقي.",
      "protocolEn": "GCS = E (1–4) + V (1–5) + M (1–6), range 3–15. Record as three numbers (E4V5M6). Intubated patients score V1/VT explicitly. 13–15 mild, 9–12 moderate, ≤ 8 severe — secure the airway and consider cervical spine protection.",
      "titleAr": "مقياس غلاسكو للوعي — المكوّنات وحدّ تأمين مجرى الهواء",
      "titleEn": "Glasgow Coma Scale — components and airway threshold",
      "topicKeys": [
        "GCS",
        "glasgow coma scale",
        "غلاسكو",
        "مقياس الوعي",
        "coma",
        "E4V5M6"
      ]
    },
    {
      "chapterReference": "Respiratory — Community-acquired pneumonia",
      "evidenceCertainty": "Textbook deck",
      "id": "icu_curb65",
      "protocolAr": "CURB-65 = تشوش + يوريا > 7 ممول/لتر + تنفس ≥ 30 + ضغط (انقباضي < 90 أو انبساطي ≤ 60) + عمر ≥ 65. 0–1 منخفض (علاج فموي منزلي)، 2 متوسط (تنويم/مراقبة)، ≥ 3 عالٍ (تنويم وتقييم عناية عند 4–5).",
      "protocolEn": "CURB-65 = Confusion + Urea > 7 mmol/L (BUN > 19 mg/dL) + RR ≥ 30 + BP (SBP < 90 or DBP ≤ 60) + age ≥ 65. 0–1 low (home oral therapy), 2 moderate (admit/observe), ≥ 3 high (admit; ICU assessment at 4–5).",
      "titleAr": "CURB-65 — خطورة الالتهاب الرئوي المكتسب من المجتمع",
      "titleEn": "CURB-65 — community-acquired pneumonia severity",
      "topicKeys": [
        "CURB-65",
        "pneumonia severity",
        "كراب",
        "التهاب رئوي",
        "CAP"
      ]
    },
    {
      "chapterReference": "Haematology — Venous thromboembolism",
      "evidenceCertainty": "Textbook deck",
      "id": "icu_wells",
      "protocolAr": "DVT: سرطان نشط، شلل/تجبير، ملازمة السرير > 3 أيام أو جراحة كبرى خلال 12 أسبوعاً، ألم على مسار الوريد، تورّم الساق كلها، فرق ربلة > 3 سم، وذمة انطباعية، أوردة سطحية — كل بند +1؛ تشخيص بديل −2. ≤ 0 منخفض، 1–2 متوسط، ≥ 3 عالٍ. PE: علامات DVT +3، PE أرجح +3، نبض > 100 +1.5، تجبير/جراحة +1.5، VTE سابقة +1.5، نفث دم +1، سرطان +1، عمر > 65 +1. ≤ 4 غير محتمل (D-dimer معدّل بالعمر)، > 4 محتمل (CTPA).",
      "protocolEn": "DVT: active cancer, paralysis/cast, bedridden > 3 d or major surgery within 12 weeks, deep venous tenderness, whole-leg swelling, calf difference > 3 cm, pitting oedema, collateral superficial veins, previous DVT each +1; alternative diagnosis −2. ≤ 0 low, 1–2 moderate, ≥ 3 high. PE: DVT signs +3, PE more likely +3, HR > 100 +1.5, immobilisation/surgery +1.5, previous VTE +1.5, haemoptysis +1, malignancy +1, age > 65 +1. ≤ 4 unlikely (age-adjusted D-dimer), > 4 likely (CTPA).",
      "titleAr": "مقياس ويلز — الجلطة الوريدية العميقة والانسداد الرئوي",
      "titleEn": "Wells scores — DVT and pulmonary embolism",
      "topicKeys": [
        "Wells",
        "DVT",
        "pulmonary embolism",
        "ويلز",
        "جلطة وريدية",
        "انسداد رئوي",
        "D-dimer"
      ]
    },
    {
      "chapterReference": "Obstetrics — Immediate care of the newborn",
      "evidenceCertainty": "Textbook deck",
      "id": "icu_apgar",
      "protocolAr": "APGAR = اللون + النبض + المنعكس + النغمة + التنفس، كل بند 0–2، عند الدقيقة 1 و5 (و10 عند الحاجة). 7–10 طبيعي، 4–6 اضطراب متوسط، 0–3 شديد — أنعش أولاً ثم سجّل؛ والمقياس لا يتنبأ بالتطور العصبي البعيد.",
      "protocolEn": "APGAR = Appearance + Pulse + Grimace + Activity + Respiration, each 0–2, at 1 and 5 minutes (and 10 if needed). 7–10 normal, 4–6 moderate depression, 0–3 severe — resuscitate first, score afterwards; APGAR does not predict long-term neurodevelopment.",
      "titleAr": "أبغار — تقييم المولود عند الدقيقة 1 و5",
      "titleEn": "APGAR — newborn assessment at 1 and 5 minutes",
      "topicKeys": [
        "APGAR",
        "أبغار",
        "newborn",
        "مولود",
        "neonatal resuscitation"
      ]
    },
    {
      "chapterReference": "Hepatology — Cirrhosis and portal hypertension",
      "evidenceCertainty": "Textbook deck",
      "id": "icu_child_pugh_meld",
      "protocolAr": "تشايلد-بو = بيليروبين + ألبومين + INR + استسقاء + اعتلال دماغي، كل بند 1–3؛ 5–6 A، 7–9 B، 10–15 C. MELD = 3.78×ln(بيليروبين) + 11.2×ln(INR) + 9.57×ln(كرياتينين) + 6.43، بالقيم الصغرى 1.0 وسقف كرياتينين 4.0؛ ≤ 9 منخفض، 10–19 متوسط، ≥ 20 عالٍ.",
      "protocolEn": "Child-Pugh = bilirubin + albumin + INR/PT + ascites + encephalopathy, each 1–3; 5–6 A, 7–9 B, 10–15 C. MELD = 3.78×ln(bilirubin) + 11.2×ln(INR) + 9.57×ln(creatinine) + 6.43, values floored at 1.0 and creatinine capped at 4.0; ≤ 9 low, 10–19 moderate, ≥ 20 high.",
      "titleAr": "تشايلد-بو وMELD — شدة التشمع وأولوية الزرع",
      "titleEn": "Child-Pugh and MELD — cirrhosis severity and transplant priority",
      "topicKeys": [
        "Child-Pugh",
        "MELD",
        "تشايلد",
        "تشمع",
        "cirrhosis",
        "transplant",
        "زرع كبد"
      ]
    },
    {
      "chapterReference": "Cardiology — Atrial fibrillation",
      "evidenceCertainty": "Textbook deck",
      "id": "icu_chads_vasc",
      "protocolAr": "قصور قلب +1، ضغط +1، عمر ≥ 75 (+2)، سكري +1، سكتة/TIA/انصمام (+2)، مرض وعائي +1، عمر 65–74 (+1)، أنثى +1. 0 (ذكر)/1 (أنثى) منخفض؛ 1 (ذكر)/2 (أنثى) يُناقش التخثر؛ ≥ 2 (ذكر)/≥ 3 (أنثى) يُوصى به، مع قراءة HAS-BLED.",
      "protocolEn": "Congestive heart failure +1, hypertension +1, age ≥ 75 +2, diabetes +1, stroke/TIA/thromboembolism +2, vascular disease +1, age 65–74 +1, female +1. 0 (male)/1 (female) low; 1 (male)/2 (female) consider anticoagulation; ≥ 2 (male)/≥ 3 (female) recommend it, read against HAS-BLED.",
      "titleAr": "CHA2DS2-VASc — خطر السكتة في الرجفان الأذيني",
      "titleEn": "CHA2DS2-VASc — stroke risk in atrial fibrillation",
      "topicKeys": [
        "CHA2DS2-VASc",
        "HAS-BLED",
        "atrial fibrillation",
        "الرجفان الأذيني",
        "anticoagulation",
        "مضاد تخثر"
      ]
    }
  ],
  "family": "CRITICAL_GENERIC",
  "publicationYear": 2024,
  "publisher": "Al-Anhar Specialized Hospital — Critical Care Deck"
};
