package com.example.domain.vision

/**
 * PR-018 — the exact instructions the vision model receives, in one place.
 *
 * ## Why the prompts live in the domain layer and not in the UI
 *
 * They are a clinical contract, not copy. The model is told *what shape* to answer in (pure JSON for a
 * table, a findings/impression pair for a film), because the app parses that answer and writes numbers
 * into a patient's record. A prompt edited inside a composable is a prompt nobody can test; here every
 * string is asserted by `verification/VisionStructuredReaderCheck.kt`.
 *
 * ## Why JSON, when the gateway wraps every answer in four sections
 *
 * The gateway's wrapper is a *presentation* contract (التقييم / الخطة / الفحوصات / المراجع) and it is
 * applied server-side to whatever the model wrote. Asking the model for JSON means the numbers can be
 * extracted deterministically from the wrapped text — the parser looks for the object inside the prose —
 * instead of re-reading Arabic sentences with a regex, which is precisely the brittleness PR-018 removes.
 *
 * ## The abbreviation rule
 *
 * Syrian laboratory printouts use the classical names (S-GOT, S-GPT, S.Urea, RBS) while the hospital's
 * case form uses the modern ones (AST, ALT, BUN, Glucose). The model is told the mapping *and* the app
 * applies it again locally, so a model that ignores the instruction cannot put a transaminase in the
 * wrong field: the local map is the authority, the model's is a convenience.
 */
object VisionPrompts {

    /** The compact JSON schema, shared by the assertion in the verification suite. */
    const val LAB_SCHEMA: String =
        """{"labs":[{"name":"S-GOT","standard":"AST","value":"45","unit":"U/L","ref":"<40"}],"notes":""}"""

    const val LAB_TABLE_AR: String =
        "أنت قارئ جداول مخبرية في مستشفى الأنهار التخصصي. الصورة تقرير مخبري عربي/إنجليزي، وقد يكون " +
            "متعدد الأعمدة (Biochemistry / Hematology / Electrolytes / Vitamins).\n" +
            "أعد **JSON فقط** بلا أي شرح خارجه، بهذه الصيغة حرفياً:\n" + LAB_SCHEMA + "\n" +
            "القواعد:\n" +
            "1. استخرج كل تحليل ظاهر مع قيمته ووحدته والمجال المرجعي إن وُجد.\n" +
            "2. حوّل الاختصارات الكلاسيكية إلى الحديثة في الحقل standard: " +
            "S-GOT=AST، SGOT=AST، GOT=AST، S-GPT=ALT، SGPT=ALT، GPT=ALT، S-ALP=ALP، " +
            "S.Urea=Urea، BUN=BUN، RBS=FBS=Glucose، T.Chol=Cholesterol، " +
            "S.Creat=S.Creatinine=Creatinine، TSB=Total Bilirubin، " +
            "Na+=Sodium، K+=Potassium، Cl-=Chloride، Ca++=Calcium، iCa=Ionized Calcium، " +
            "Mg=Magnesium، PO4=Phosphate، Hb=HGB، Hct=PCV، WBC=TLC، PLT=Platelets، " +
            "CRP=CRP، ESR=ESR، PT=PT، INR=INR، APTT=PTT، Vit D=Vitamin D، Vit B12=Vitamin B12.\n" +
            "3. لا تخترع رقماً غير مقروء. إن كان الرقم غير واضح ضع value=\"\".\n" +
            "4. لا تُشخّص ولا تُعلّق طبياً؛ المطلوب جدول أرقام فقط.\n" +
            "5. لا تكتب أي ملاحظة عن مصدر أو مرجع غير معتمد."

    const val LAB_TABLE_EN: String =
        "You are a laboratory table reader at Al-Anhar Specialist Hospital. The image is a lab report, " +
            "often multi-column (Biochemistry / Hematology / Electrolytes / Vitamins).\n" +
            "Return **JSON only**, exactly this shape:\n" + LAB_SCHEMA + "\n" +
            "Rules:\n" +
            "1. Extract every visible analyte with its value, unit and reference range when present.\n" +
            "2. Convert classical abbreviations to modern ones in `standard`: " +
            "S-GOT/SGOT/GOT=AST, S-GPT/SGPT/GPT=ALT, S-ALP=ALP, S.Urea=Urea, RBS/FBS=Glucose, " +
            "S.Creat=Creatinine, TSB=Total Bilirubin, Na+=Sodium, K+=Potassium, Cl-=Chloride, " +
            "Ca++=Calcium, iCa=Ionized Calcium, Mg=Magnesium, PO4=Phosphate, Hb=HGB, Hct=PCV, " +
            "WBC=TLC, PLT=Platelets, APTT=PTT, Vit D=Vitamin D, Vit B12=Vitamin B12.\n" +
            "3. Never invent an unreadable number; use value=\"\" when the digit is unclear.\n" +
            "4. Do not diagnose and do not comment clinically; this is a number table.\n" +
            "5. Never cite an informal or personal source."

    const val IMAGING_SCHEMA: String =
        """{"modality":"CT","region":"chest","findings":["..."],"impression":"..."}"""

    const val IMAGING_AR: String =
        "أنت قارئ تقارير أشعة في مستشفى الأنهار التخصصي. الصورة تقرير أشعة سينية أو مقطعية أو رنين أو " +
            "سونار أو إيكو.\n" +
            "أعد **JSON فقط** بهذه الصيغة:\n" + IMAGING_SCHEMA + "\n" +
            "modality ∈ XR | CT | MRI | US | Echo، وregion هو العضو أو المنطقة، وfindings قائمة " +
            "الموجودات الحرفية الموجودة في التقرير، وimpression هو الانطباع النهائي كما ورد.\n" +
            "لا تُضف موجودات غير مذكورة، ولا تُشخّص تشخيصاً جديداً، ولا تذكر أي مصدر غير معتمد."

    const val IMAGING_EN: String =
        "You are a radiology report reader at Al-Anhar Specialist Hospital. The image is a plain film, " +
            "CT, MRI, ultrasound or echocardiography report.\n" +
            "Return **JSON only**:\n" + IMAGING_SCHEMA + "\n" +
            "modality ∈ XR | CT | MRI | US | Echo; region is the anatomical area; findings lists the " +
            "literal findings stated in the report; impression is the stated conclusion.\n" +
            "Add nothing that is not written, make no new diagnosis, and never cite an informal source."

    const val ECG_SCHEMA: String =
        """{"rhythm":"","rate":"","axis":"","pr":"","qrs":"","qtc":"","findings":["..."],"impression":"..."}"""

    const val ECG_AR: String =
        "أنت قارئ تخطيط قلب كهربائي (ECG 12-Lead) في مستشفى الأنهار التخصصي. الصورة شريط تخطيط أو " +
            "تقرير تخطيط.\n" +
            "أعد **JSON فقط** بهذه الصيغة:\n" + ECG_SCHEMA + "\n" +
            "اذكر النظم والتردد والمحور وفواصل PR وQRS وQTc، ثم الموجودات (ST، T، Q، إيقاع، حصار…) " +
            "والانطباع النهائي. إن كان الشريط غير مقروء اترك القيم فارغة ولا تخمّن.\n" +
            "لا تذكر أي مصدر غير معتمد."

    const val ECG_EN: String =
        "You are a 12-lead ECG reader at Al-Anhar Specialist Hospital. The image is a rhythm strip or " +
            "an ECG report.\n" +
            "Return **JSON only**:\n" + ECG_SCHEMA + "\n" +
            "Give rhythm, rate, axis, PR, QRS, QTc, then the findings (ST, T, Q, rhythm, block…) and the " +
            "impression. If the strip is unreadable, leave the values empty rather than guessing.\n" +
            "Never cite an informal source."

    const val ASSISTANT_AR: String =
        "اقرأ الصورة المرفقة قراءة استشارية: ما التشخيص الصريح، وما خطة التدخل العاجل، وما المحاذير " +
            "القاتلة، وما الفحوصات اللازمة؟ التزم بأقسام التقييم والخطة والفحوصات والمراجع."

    const val ASSISTANT_EN: String =
        "Read the attached image as a consultant: the explicit diagnosis, the immediate management, the " +
            "fatal contraindications, and the investigations required. Keep the assessment, plan, " +
            "investigations and references sections."

    fun labTable(isArabic: Boolean): String = if (isArabic) LAB_TABLE_AR else LAB_TABLE_EN

    fun imaging(isArabic: Boolean): String = if (isArabic) IMAGING_AR else IMAGING_EN

    fun ecg(isArabic: Boolean): String = if (isArabic) ECG_AR else ECG_EN

    fun assistant(isArabic: Boolean): String = if (isArabic) ASSISTANT_AR else ASSISTANT_EN

    /** One prompt per capture kind — the single lookup the controller uses. */
    fun forKind(kind: VisionKind, isArabic: Boolean): String = when (kind) {
        VisionKind.LAB_TABLE -> labTable(isArabic)
        VisionKind.IMAGING -> imaging(isArabic)
        VisionKind.ECG -> ecg(isArabic)
        VisionKind.ASSISTANT -> assistant(isArabic)
    }
}
