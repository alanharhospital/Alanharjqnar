package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.local.ExportedReportEntity
import com.example.data.local.JournalDatabase
import com.example.data.repository.ClinicalReportPdfExporter
import com.example.data.repository.ClinicalSafetyScreener
import com.example.domain.model.ClinicalCaseAnalysisResult
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.DifferentialDiagnosisItem
import com.example.domain.model.MissingInfoItem
import com.example.domain.model.MissingPriority
import com.example.domain.model.ResearchArticle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase1DatabaseAndPdfTest {

    companion object {
        private const val TEST_DB_NAME = "migration_test_journal.db"
    }

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java
    )

    @Test
    fun roomMigration_v1ToV2_preservesAllExistingDataAndCreatesExportedReports() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(TEST_DB_NAME)

        // 1. Create real SQLite v1 database from exported 1.json schema asset
        val v1Db = migrationHelper.createDatabase(TEST_DB_NAME, 1)
        v1Db.execSQL(
            """
            INSERT INTO cached_articles (
                articleKey, title, authors, journal, publicationDate, abstractText,
                doi, pmid, pmcid, publicationType, sourceDatabase, citationCount,
                publisherUrl, openAccess, fullTextAvailable, pdfUrl, localPdfPath,
                preprint, retracted, retrievedAt, specialtyTrack, cachedAtMillis
            ) VALUES (
                'doi:10.1000/ards-2025',
                'Protective Mechanical Ventilation in Severe ARDS',
                'Al-Qahwi A, Smith J',
                'Intensive Care Medicine',
                '2025-11-10',
                'Low tidal volume ventilation strategy.',
                '10.1000/ards-2025',
                '40012345',
                'PMC123456',
                'Randomized Controlled Trial',
                'PubMed',
                42,
                'https://doi.org/10.1000/ards-2025',
                1,
                1,
                'https://example.org/ards.pdf',
                '/data/user/0/com.aistudio.alanharjournal.qrxvkt/files/pdfs/ards.pdf',
                0,
                0,
                '2026-01-15T10:00:00Z',
                'RESPIRATORY_CARE',
                1768471200000
            )
            """.trimIndent()
        )
        v1Db.execSQL(
            """
            INSERT INTO sync_logs (sourceName, status, message, discoveredCount, timestampMillis)
            VALUES ('PubMed', 'SUCCESS', 'Synced 18 ICU articles', 18, 1768471250000)
            """.trimIndent()
        )
        v1Db.close()

        // 2. Run MIGRATION_1_2 and validate schema identity against exported 2.json asset
        val migratedDb = migrationHelper.runMigrationsAndValidate(
            TEST_DB_NAME,
            2,
            true,
            JournalDatabase.MIGRATION_1_2
        )

        // Check indexes exist on SQLite schema
        migratedDb.query("PRAGMA index_list(`cached_articles`)").use { cursor ->
            val indexNames = mutableListOf<String>()
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) indexNames += cursor.getString(nameIdx)
            assertTrue(
                "Expected index_cached_articles_cachedAtMillis, got $indexNames",
                indexNames.contains("index_cached_articles_cachedAtMillis")
            )
        }
        migratedDb.close()

        // 3. Re-open through Room v2 DB and confirm all v1 records remain intact + new DAO works
        val roomDb = Room.databaseBuilder(context, JournalDatabase::class.java, TEST_DB_NAME)
            .addMigrations(JournalDatabase.MIGRATION_1_2, JournalDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            val preservedArticle = roomDb.cachedArticleDao().getByKey("doi:10.1000/ards-2025")
            assertEquals("Protective Mechanical Ventilation in Severe ARDS", preservedArticle?.title)
            assertEquals("/data/user/0/com.aistudio.alanharjournal.qrxvkt/files/pdfs/ards.pdf", preservedArticle?.localPdfPath)
            assertEquals(42, preservedArticle?.citationCount)

            val preservedLogs = roomDb.syncLogDao().observeSyncLogs().first()
            assertEquals(1, preservedLogs.size)
            assertEquals("PubMed", preservedLogs.first().sourceName)
            assertEquals(18, preservedLogs.first().discoveredCount)

            val insertedId = roomDb.exportedReportDao().insertReport(
                ExportedReportEntity(
                    reportTitle = "ARDS Educational Case Report",
                    languageCode = "ar",
                    filePath = "/tmp/report_ar.pdf",
                    pageCount = 2,
                    createdAtMillis = 1768472000000L
                )
            )
            assertTrue(insertedId > 0L)
            val savedReports = roomDb.exportedReportDao().observeExportedReports().first()
            assertEquals(1, savedReports.size)
            assertEquals("ar", savedReports.first().languageCode)
            assertEquals(2, savedReports.first().pageCount)
        } finally {
            roomDb.close()
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pdfExporter_rendersMultiPageArabicRtlAndEnglishLtrViaNativeSkiaPipeline() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exporter = ClinicalReportPdfExporter(context)

        val caseInput = ClinicalCaseInput(
            ageYears = "58",
            demographicsNote = "Male, ICU Bed 4 (de-identified)",
            chiefComplaint = "ضيق تنفس حاد ومتسارع مع نقص أكسجة مقاوم للأكسجين الاعتيادي",
            preliminaryDiagnosis = "متلازمة الضائقة التنفسية الحادة الشديدة (Severe ARDS)",
            abgPh = "7.21",
            paco2MmHg = "56",
            pao2MmHg = "58",
            fio2Fraction = "0.85",
            peepCmH2o = "14",
            tidalVolumeMl = "380",
            lactateMmolL = "3.8",
            spo2Percent = "86",
            heartRateBpm = "118",
            bloodPressureMmHg = "88/54"
        )
        val safety = ClinicalSafetyScreener.screen(caseInput)

        val longRefs = (1..12).map { idx ->
            "https://doi.org/10.1001/jama.2025.00$idx — ESICM & ATS Clinical Practice Guidelines Update 2024/2025 (Ref #$idx): Protective Ventilation, PEEP Titration & Prone Positioning in Severe ARDS"
        }

        val arabicAnalysis = ClinicalCaseAnalysisResult(
            identifiedTopic = "متلازمة الضائقة التنفسية الحادة الشديدة (Severe ARDS) مع حُماض تنفسي حاد",
            availableInformationSummary = "مؤشر الأكسجة PaO2/FiO2 يساوي تقريباً 68 mmHg على FiO2 0.85 و PEEP 14 cmH2O، مع حُماض تنفسي واستقلابي مختلط (pH 7.21, PaCO2 56 mmHg, Lactate 3.8 mmol/L) وانخفاض تشبع الأكسجين SpO2 86%.",
            establishedMedicalEvidence = "تستند متلازمة ARDS إلى معايير برلين المحدثة (2023 Global Definition): بدء حاد خلال أسبوع واحد، ارتشاحات رئوية ثنائية الجانب، وفشل تنفسي ناقص الأكسجة مع PaO2/FiO2 <= 100 mmHg في الدرجة الشديدة.",
            publishedGuidelinesSummary = "توصي إرشادات ESICM 2023 و ATS 2024 باستخدام التهوية الواقية للرئة بحجم مدي منخفض 4–8 mL/kg IBW، والحفاظ على ضغط الهضبة Plateau Pressure < 30 cmH2O، وتطبيق وضعية الانبطاح Prone Positioning لمدة 12–16 ساعة يومياً عند PaO2/FiO2 < 150 mmHg.",
            researchFindingsSummary = "أظهرت الدراسات السريرية الحديثة في عامي 2024–2025 تحسناً في البقاء عند معايرة PEEP وتطبيق التنفس الواقي المبكر ومراقبة Driving Pressure < 15 cmH2O في وحدات العناية المركزة.",
            aiEducationalInterpretation = "هذا التفسير تعليمي معرفي لدعم الفريق الطبي: القيم الموثقة تشير إلى نقص أكسجة شديد يستوجب مراجعة فورية لميكانيكا التنفس وضغط الهضبة والبحث عن السبب الكامن (مثل الإنتان الرئوي أو الالتهاب الرئوي الشديد) دون إصدار أي أوامر علاجية آلية.",
            missingInformation = listOf(
                MissingInfoItem("Plateau Pressure", MissingPriority.ESSENTIAL, "ضروري لحساب Driving Pressure وضمان سلامة الرئة أثناء التهوية الميكانيكية"),
                MissingInfoItem("Predicted Body Weight (IBW)", MissingPriority.ESSENTIAL, "لحساب الحجم المدي المستهدف 6 mL/kg بدقة"),
                MissingInfoItem("Fluid Balance & Echo", MissingPriority.IMPORTANT, "لاستبعاد الوذمة الرئوية القلبية كسبب مشارك")
            ),
            differentialDiagnoses = listOf(
                DifferentialDiagnosisItem(
                    conditionName = "Severe ARDS Secondary to Pneumonia / Sepsis",
                    definition = "متلازمة ضائقة تنفسية حادة ناتجة عن التهاب رئوي حاد أو إنتان جهازي",
                    supportingFeatures = listOf("PaO2/FiO2 ~ 68 mmHg", "SpO2 86%", "Lactate 3.8 mmol/L"),
                    featuresArguingAgainst = listOf("لم تتوفر بعد صورة الأشعة المقطعية CT كاملة"),
                    diagnosticCriteria = "Berlin / New Global Definition of ARDS (PaO2/FiO2 <= 100 mmHg with PEEP >= 5 cmH2O)",
                    evaluationInvestigations = listOf("CXR / POCUS", "Blood & Sputum Cultures", "Procalcitonin"),
                    supportingReferences = listOf("ESICM 2023 ARDS Guidelines", "https://doi.org/10.1007/s00134-024-07123-4")
                ),
                DifferentialDiagnosisItem(
                    conditionName = "Acute Cardiogenic Pulmonary Edema",
                    definition = "وذمة رئوية قلبية حادة مصاحبة لفشل قلبي حاد أو فرط حمل السوائل",
                    supportingFeatures = listOf("Severe hypoxemia", "Mixed acidosis"),
                    featuresArguingAgainst = listOf("ارتفاع Lactate والضغط 88/54 قد يوجهان لصدمة إنتانية"),
                    diagnosticCriteria = "Elevated BNP/NT-proBNP, Echocardiographic LV/RV dysfunction",
                    evaluationInvestigations = listOf("Bedside Echocardiography", "Troponin & BNP"),
                    supportingReferences = listOf("ESC Acute Heart Failure Guidelines")
                )
            ),
            relevantInvestigations = listOf(
                "قياس ضغط الهضبة Plateau Pressure وضغط الدفع Driving Pressure",
                "مزارع الدم والبلغم (Blood & Endotracheal Aspirate Cultures)",
                "تخطيط صدى القلب بجانب السرير Bedside Echocardiography"
            ),
            assessmentChecklist = listOf("Verify IBW mL/kg", "Measure Pplat", "Review lactate clearance"),
            traceableReferences = longRefs
        )

        val studies = listOf(
            ResearchArticle(
                articleKey = "pmid:390001",
                title = "ESICM Guidelines on Acute Respiratory Distress Syndrome: Definition, Phenotyping and Respiratory Support",
                authors = "Grasselli G et al.",
                journal = "Intensive Care Medicine",
                publicationDate = "2024-06-15",
                abstractText = "Evidence-based European Society of Intensive Care Medicine recommendations for ARDS management.",
                doi = "10.1007/s00134-024-07123-4"
            ),
            ResearchArticle(
                articleKey = "pmid:390002",
                title = "Driving Pressure and Mechanical Power Targets in Mechanically Ventilated ICU Patients",
                authors = "Amato MBP et al.",
                journal = "NEJM Evidence",
                publicationDate = "2025-02-01",
                abstractText = "Evaluation of driving pressure limits and lung protective ventilation outcomes in severe ARDS.",
                doi = "10.1056/EVIDoa2400123"
            )
        )

        val previewDir = File("/app/applet/.aistudio/artifacts/brain/7e42f4bc-071d-4743-ac87-6ebf549dc215/pdf_previews")
            .takeIf { it.parentFile?.exists() == true }
            ?: File(System.getProperty("java.io.tmpdir"), "alanhar_pdf_previews")
        previewDir.mkdirs()

        val arabicBitmaps = exporter.renderPreviewBitmaps(
            caseInput = caseInput,
            safety = safety,
            analysis = arabicAnalysis,
            studies = studies,
            isArabic = true,
            timestampLabel = "2026-11-20 19:00"
        )
        assertTrue("Arabic report should paginate across multiple pages", arabicBitmaps.size >= 2)
        arabicBitmaps.forEachIndexed { idx, bmp ->
            val outPng = File(previewDir, "arabic_report_page_${idx + 1}.png")
            outPng.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue("Rendered Arabic PNG must be non-empty", outPng.exists() && outPng.length() > 10_000L)
        }

        val englishCaseInput = caseInput.copy(
            chiefComplaint = "Acute progressive dyspnea with refractory hypoxemia",
            preliminaryDiagnosis = "Severe Acute Respiratory Distress Syndrome (ARDS)"
        )
        val englishAnalysis = arabicAnalysis.copy(
            identifiedTopic = "Severe Acute Respiratory Distress Syndrome (ARDS) with Mixed Acidemia",
            availableInformationSummary = "PaO2/FiO2 ratio is ~68 mmHg on FiO2 0.85 and PEEP 14 cmH2O, with pH 7.21, PaCO2 56 mmHg, Lactate 3.8 mmol/L, SpO2 86%, BP 88/54 mmHg.",
            establishedMedicalEvidence = "Global Definition / Berlin Criteria for Severe ARDS require acute onset within 1 week, bilateral opacities not fully explained by effusions or collapse, and PaO2/FiO2 <= 100 mmHg on PEEP >= 5 cmH2O.",
            publishedGuidelinesSummary = "ESICM 2023 and ATS 2024 guidelines recommend lung-protective ventilation targeting 4-8 mL/kg IBW, plateau pressure < 30 cmH2O, and prone positioning 12-16 h/day when PaO2/FiO2 < 150 mmHg.",
            researchFindingsSummary = "Recent multicenter trials highlight individualized PEEP titration and keeping driving pressure < 15 cmH2O to reduce ventilator-induced lung injury.",
            aiEducationalInterpretation = "Educational Clinical Knowledge-Support: Severe hypoxemic respiratory failure with hemodynamic instability requires immediate bedside team evaluation, lung-protective mechanics audit, and source-control workup.",
            missingInformation = listOf(
                MissingInfoItem("Plateau Pressure", MissingPriority.ESSENTIAL, "Needed to calculate Driving Pressure and verify lung-protective mechanics"),
                MissingInfoItem("Predicted Body Weight (IBW)", MissingPriority.ESSENTIAL, "Required to set target 6 mL/kg tidal volume accurately"),
                MissingInfoItem("Fluid Balance & Echo", MissingPriority.IMPORTANT, "Helps evaluate cardiogenic pulmonary edema overlap")
            ),
            differentialDiagnoses = listOf(
                DifferentialDiagnosisItem(
                    conditionName = "Severe ARDS Secondary to Pneumonia / Sepsis",
                    definition = "Acute respiratory distress syndrome secondary to severe pulmonary or systemic infection",
                    supportingFeatures = listOf("PaO2/FiO2 ~ 68 mmHg", "SpO2 86%", "Lactate 3.8 mmol/L"),
                    featuresArguingAgainst = listOf("Full chest CT not yet available"),
                    diagnosticCriteria = "Berlin / New Global Definition of ARDS (PaO2/FiO2 <= 100 mmHg with PEEP >= 5 cmH2O)",
                    evaluationInvestigations = listOf("CXR / POCUS", "Blood & Sputum Cultures", "Procalcitonin"),
                    supportingReferences = listOf("ESICM 2023 ARDS Guidelines", "https://doi.org/10.1007/s00134-024-07123-4")
                ),
                DifferentialDiagnosisItem(
                    conditionName = "Acute Cardiogenic Pulmonary Edema",
                    definition = "Acute hydrostatic pulmonary edema due to acute heart failure or fluid overload",
                    supportingFeatures = listOf("Severe hypoxemia", "Mixed acidosis"),
                    featuresArguingAgainst = listOf("Elevated lactate and BP 88/54 favor septic shock etiology"),
                    diagnosticCriteria = "Elevated BNP/NT-proBNP, Echocardiographic LV/RV dysfunction",
                    evaluationInvestigations = listOf("Bedside Echocardiography", "Troponin & BNP"),
                    supportingReferences = listOf("ESC Acute Heart Failure Guidelines")
                )
            ),
            relevantInvestigations = listOf(
                "Measure Plateau Pressure and Driving Pressure",
                "Blood & Endotracheal Aspirate Cultures",
                "Bedside Lung Ultrasound & Echocardiography"
            )
        )

        val englishBitmaps = exporter.renderPreviewBitmaps(
            caseInput = englishCaseInput,
            safety = safety,
            analysis = englishAnalysis,
            studies = studies,
            isArabic = false,
            timestampLabel = "2026-11-20 19:00"
        )
        assertTrue("English report should paginate across multiple pages", englishBitmaps.size >= 2)
        englishBitmaps.forEachIndexed { idx, bmp ->
            val outPng = File(previewDir, "english_report_page_${idx + 1}.png")
            outPng.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue("Rendered English PNG must be non-empty", outPng.exists() && outPng.length() > 10_000L)
        }

        // Verify PrintManager integration on Activity context
        val dummyPdf = File(System.getProperty("java.io.tmpdir"), "print_dispatch_check.pdf").apply {
            writeText("%PDF-1.4\n%Test\n")
        }
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val printResult = exporter.printPdf(activity, dummyPdf, "AlAnhar_Test_Print")
        assertTrue("PrintManager integration should succeed on Activity context", printResult.isSuccess)
    }
}
