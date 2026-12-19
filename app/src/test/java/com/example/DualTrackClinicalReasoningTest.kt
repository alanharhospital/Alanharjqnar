package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.JournalDatabase
import com.example.data.remote.AcademicNetworkClients
import com.example.data.remote.MultiDatabaseSearchService
import com.example.data.repository.ClinicalReportPdfExporter
import com.example.data.repository.ClinicalSafetyScreener
import com.example.data.repository.FirestoreJournalRepository
import com.example.data.repository.GeminiScientificAssistant
import com.example.domain.clinical.ClinicalGuidelinesBridge
import com.example.domain.clinical.DualTrackClinicalEngine
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.PatientSex
import com.example.domain.model.ResearchArticle
import com.example.domain.model.SafetyAlertLevel
import com.example.domain.model.SearchFilters
import com.example.ui.viewmodel.ClinicalIntelligenceViewModel
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DualTrackClinicalReasoningTest {

    private lateinit var context: Context
    private lateinit var db: JournalDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ClinicalGuidelinesBridge.consumeQuery()
    }

    @After
    fun tearDown() {
        ClinicalGuidelinesBridge.consumeQuery()
        db.close()
    }

    @Test
    fun liverDecompensationCase_preservesPrimaryImpression_andExpandsObjectiveTrack2Differentials() = runBlocking {
        val input = ClinicalCaseInput(
            ageYears = "58",
            sex = PatientSex.MALE,
            chiefComplaint = "Abdominal distension, fever, and confusion",
            preliminaryDiagnosis = "Decompensated Liver Cirrhosis",
            bloodPressureMmHg = "84/48",
            heartRateBpm = "118",
            temperatureCelsius = "38.6",
            spo2Percent = "94",
            lactateMmolL = "4.2",
            labWbcKUl = "16.5",
            labPlateletsKUl = "68",
            labCreatinineMgDl = "2.4",
            labBilirubinMgDl = "5.8",
            labAlbuminGDl = "2.1",
            labInr = "2.3",
            ultrasoundFindings = "Moderate ascites and cirrhotic liver"
        )
        val safety = ClinicalSafetyScreener.screen(input)
        val base = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = input,
            safety = safety,
            isArabic = false
        )

        // Track 1 preserves Doctor's Primary Impression
        assertTrue(base.primaryTrack.hasPrimaryDiagnosis)
        assertEquals("Decompensated Liver Cirrhosis", base.primaryTrack.enteredDiagnosis)
        assertEquals(SafetyAlertLevel.URGENT, base.primaryTrack.triageLevel)
        assertTrue(base.primaryTrack.prioritiesEn.isNotEmpty())
        assertTrue(
            "Cirrhosis workup should highlight diagnostic paracentesis",
            base.primaryTrack.missingWorkup.any {
                it.fieldName.contains("Paracentesis", ignoreCase = true) ||
                    it.fieldName.contains("Ascitic", ignoreCase = true)
            }
        )

        // Track 2 generates objective differentials without leaking unrelated ARDS
        val ids = base.candidateDifferentials.map { it.id }
        assertTrue("Expected SBP candidate, got $ids", "sbp" in ids)
        assertTrue("Expected Septic Shock candidate, got $ids", "septic_shock" in ids)
        assertTrue("Expected Hepatorenal Syndrome candidate, got $ids", "hepatorenal_syndrome" in ids)
        assertTrue("Expected ACLF candidate, got $ids", "aclf" in ids)
        assertFalse("Unrelated hepatic case must not trigger ARDS", "ards" in ids)

        val sbp = base.candidateDifferentials.first { it.id == "sbp" }
        assertTrue(sbp.patientClues.isNotEmpty())
        assertTrue(sbp.ruleInRuleOutPlanEn.isNotEmpty())
        assertTrue(sbp.clinicalRationaleEn.isNotBlank())
    }

    @Test
    fun blankPreliminaryDiagnosis_stillInfersObjectiveTrack2DifferentialsAndPhysiology() = runBlocking {
        val respAkiInput = ClinicalCaseInput(
            ageYears = "66",
            sex = PatientSex.MALE,
            preliminaryDiagnosis = "",
            bloodPressureMmHg = "82/46",
            heartRateBpm = "122",
            respiratoryRateBpm = "30",
            spo2Percent = "85",
            abgPh = "7.22",
            paco2MmHg = "68",
            pao2MmHg = "56",
            fio2Fraction = "0.60",
            lactateMmolL = "3.8",
            labCreatinineMgDl = "3.1",
            labPotassiumMeqL = "6.2",
            chestXray = "Bilateral diffuse infiltrates"
        )
        val safety = ClinicalSafetyScreener.screen(respAkiInput)
        val res = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = respAkiInput,
            safety = safety,
            isArabic = true
        )

        assertFalse(res.primaryTrack.hasPrimaryDiagnosis)
        val ids = res.candidateDifferentials.map { it.id }
        assertTrue("Expected ARDS candidate, got $ids", "ards" in ids)
        assertTrue("Expected Hypercapnic COPD candidate, got $ids", "hypercapnic_copd" in ids)
        assertTrue("Expected Septic Shock candidate, got $ids", "septic_shock" in ids)
        assertTrue("Expected AKI/Hyperkalemia candidate, got $ids", "aki_hyperkalemia" in ids)
        assertNotNull(res.patientCrClMlMin)
        assertTrue(res.physiologicalInsights.isNotEmpty())
    }

    @Test
    fun vaultAndMasterDrugsEnrichment_attachesBookCitationsAndPatientCrClRenalDosing() = runBlocking {
        val input = ClinicalCaseInput(
            ageYears = "64",
            sex = PatientSex.MALE,
            preliminaryDiagnosis = "Spontaneous Bacterial Peritonitis and Septic Shock",
            bloodPressureMmHg = "80/45",
            heartRateBpm = "124",
            temperatureCelsius = "38.9",
            lactateMmolL = "4.6",
            labWbcKUl = "18.2",
            labCreatinineMgDl = "2.8",
            labBilirubinMgDl = "4.4",
            ultrasoundFindings = "Ascites"
        )
        val safety = ClinicalSafetyScreener.screen(input)
        val base = DualTrackClinicalEngine.analyzePureDeterministicOnDefault(
            input = input,
            safety = safety,
            isArabic = false
        )
        val enriched = DualTrackClinicalEngine.enrichDualTrackWithVaults(
            base = base,
            input = input,
            context = null,
            isArabic = false
        )

        assertTrue(enriched.isVaultEnriched)
        val allRefs = enriched.primaryTrack.vaultReferences +
            enriched.candidateDifferentials.flatMap { it.vaultReferences }
        assertTrue("Expected textbook/vault citations with book titles", allRefs.isNotEmpty())
        assertTrue(allRefs.any { it.bookTitle.isNotBlank() && it.pageReference.isNotBlank() })

        val allDrugs = enriched.primaryTrack.matchedDrugs +
            enriched.candidateDifferentials.flatMap { it.matchedDrugs }
        assertTrue("Expected matched ICU drugs from master_clinical_drugs_vault.json", allDrugs.isNotEmpty())
        assertTrue(
            "Expected patient-specific CrCl renal dosing notice",
            allDrugs.any { it.patientSpecificRenalAdvice.contains("CrCl", ignoreCase = true) }
        )
    }

    @Test
    fun clinicalGuidelinesBridge_publishesAndConsumesOnce() {
        ClinicalGuidelinesBridge.publishQuery("Hepatorenal Syndrome")
        assertEquals("Hepatorenal Syndrome", ClinicalGuidelinesBridge.pendingQuery.value)
        assertEquals("Hepatorenal Syndrome", ClinicalGuidelinesBridge.consumeQuery())
        assertNull(ClinicalGuidelinesBridge.pendingQuery.value)
    }

    @Test
    fun viewModel_updatesDualTrackStateOnCaseInput_andPopulatesDiagnosisVaults() {
        val noNetClients = object : AcademicNetworkClients() {
            override suspend fun searchPubMed(filters: SearchFilters, page: Int, pageSize: Int) = emptyList<ResearchArticle>()
            override suspend fun searchEuropePmc(filters: SearchFilters, page: Int, pageSize: Int) = emptyList<ResearchArticle>()
            override suspend fun searchOpenAlex(filters: SearchFilters, page: Int, pageSize: Int) = emptyList<ResearchArticle>()
        }
        val vm = ClinicalIntelligenceViewModel(
            firestoreRepo = FirestoreJournalRepository(context),
            searchService = MultiDatabaseSearchService(noNetClients, db.cachedArticleDao(), db.syncLogDao()),
            geminiAssistant = GeminiScientificAssistant(),
            pdfExporter = ClinicalReportPdfExporter(context),
            currentUserId = "test-dual-track-user"
        )
        vm.bindApplicationContext(context)
        vm.updateCaseInput(isArabic = false) {
            it.copy(
                ageYears = "60",
                sex = PatientSex.MALE,
                preliminaryDiagnosis = "Severe Community Acquired Pneumonia",
                spo2Percent = "87",
                respiratoryRateBpm = "30",
                pao2MmHg = "55",
                fio2Fraction = "0.50",
                labCrpMgL = "140",
                chestXray = "Right lower lobe consolidation"
            )
        }

        val deadline = System.currentTimeMillis() + 5000L
        while (vm.dualTrackState.value == null && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val dualTrack = vm.dualTrackState.value
        assertNotNull("DualTrack state should populate automatically on input", dualTrack)
        assertTrue(dualTrack!!.primaryTrack.hasPrimaryDiagnosis)
        assertTrue(dualTrack.candidateDifferentials.isNotEmpty())

        val firstCandId = dualTrack.candidateDifferentials.first().id
        vm.selectCandidateDifferential(firstCandId)
        assertEquals(firstCandId, vm.selectedCandidateId.value)

        vm.exploreDiagnosis("ARDS", isArabic = false, bookmarkTopic = false)
        val deadline2 = System.currentTimeMillis() + 6000L
        while (vm.diagnosisVaultPearls.value.isEmpty() && System.currentTimeMillis() < deadline2) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        assertTrue("Diagnosis Explorer should surface asset vault references", vm.diagnosisVaultPearls.value.isNotEmpty())
    }
}
