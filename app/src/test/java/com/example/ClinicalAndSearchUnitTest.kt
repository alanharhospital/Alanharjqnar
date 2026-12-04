package com.example

import com.example.data.remote.AcademicHttpException
import com.example.data.repository.ClinicalErrorMapper
import com.example.data.repository.ClinicalSafetyScreener
import com.example.domain.model.ClinicalCaseInput
import com.example.domain.model.HospitalConfig
import com.example.domain.model.LabGroupKey
import com.example.domain.model.PatientSex
import com.example.domain.model.SafetyAlertLevel
import com.example.domain.model.TriStateFinding
import com.example.ui.screens.HomeFeedCopy
import com.example.ui.screens.formatIndexedDatabasesDesc
import com.example.ui.screens.formatIndexedDatabasesTitle
import com.example.ui.viewmodel.HomeJournalFeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ClinicalAndSearchUnitTest {

    @Test
    fun clinicalSafetyScreener_detectsUrgentHypoxemiaAcidemiaMapAndGcs() {
        val input = ClinicalCaseInput(
            spo2Percent = "82",
            abgPh = "7.14",
            bloodPressureMmHg = "82/50",
            mapMmHg = "58",
            gcsScore = "7",
            lactateMmolL = "4.8"
        )
        val result = ClinicalSafetyScreener.screen(input)
        assertEquals(SafetyAlertLevel.URGENT, result.overallLevel)
        assertTrue(result.flags.any { it.parameter == "SpO2" })
        assertTrue(result.flags.any { it.parameter == "Arterial pH" })
        assertTrue(result.flags.any { it.parameter == "Systolic BP" })
        assertTrue(result.flags.any { it.parameter == "MAP" })
        assertTrue(result.flags.any { it.parameter == "GCS" })
        assertTrue(result.flags.any { it.parameter == "Lactate" })
    }

    @Test
    fun clinicalSafetyScreener_detectsCautionForBorderlineTachypneaAndSpo2() {
        val input = ClinicalCaseInput(
            spo2Percent = "90",
            respiratoryRateBpm = "26",
            abgPh = "7.38"
        )
        val result = ClinicalSafetyScreener.screen(input)
        assertEquals(SafetyAlertLevel.CAUTION, result.overallLevel)
        assertEquals(2, result.flags.size)
    }

    @Test
    fun clinicalSafetyScreener_emptyInputReturnsNormalWithNoFlagsAndNoWarnings() {
        val result = ClinicalSafetyScreener.screen(ClinicalCaseInput())
        assertEquals(SafetyAlertLevel.NORMAL, result.overallLevel)
        assertTrue(result.flags.isEmpty())
        assertTrue(result.plausibilityWarnings.isEmpty())
    }

    @Test
    fun clinicalSafetyScreener_outOfPlausibleRangeProducesNonBlockingWarningOnly() {
        // Synthetic boundary test: typing "9" first digit in SpO2 or "20" in GCS
        val result = ClinicalSafetyScreener.screen(
            ClinicalCaseInput(
                spo2Percent = "9",
                gcsScore = "20",
                temperatureCelsius = "99",
                fio2Fraction = "5.0"
            ),
            isArabic = false
        )
        assertEquals(SafetyAlertLevel.NORMAL, result.overallLevel)
        assertTrue(result.flags.isEmpty())
        assertEquals(4, result.plausibilityWarnings.size)
    }

    @Test
    fun clinicalCaseInput_emptyFieldsNeverSerializedAsZeroNonNoneOrNegative() {
        val singleFieldOnly = ClinicalCaseInput(chiefComplaint = "Progressive exertional dyspnea")
        assertTrue(singleFieldOnly.hasMeaningfulInput())
        val summaryEn = singleFieldOnly.buildDeidentifiedSummaryText(isArabic = false)
        assertTrue(summaryEn.contains("Progressive exertional dyspnea"))
        assertFalse(summaryEn.contains("None", ignoreCase = true))
        assertFalse(summaryEn.contains("non", ignoreCase = true))
        assertFalse(summaryEn.contains("negative", ignoreCase = true))
        assertFalse(summaryEn.contains("0"))

        val withDemographicsNoAge = ClinicalCaseInput(
            demographicsNote = "ICU ward",
            sex = PatientSex.MALE,
            allergyStatus = TriStateFinding.NOT_ASSESSED,
            anticoagulationStatus = TriStateFinding.NEGATIVE
        )
        val enSummary = withDemographicsNoAge.buildDeidentifiedSummaryText(isArabic = false)
        assertTrue(enSummary.contains("Age=Not provided"))
        assertTrue(enSummary.contains("Sex=Male"))
        assertTrue(enSummary.contains("Drug Allergies: Not assessed"))
        assertTrue(enSummary.contains("Anticoagulation: Negative"))
        assertFalse(enSummary.contains("Pregnancy Status"))

        val arSummary = withDemographicsNoAge.buildDeidentifiedSummaryText(isArabic = true)
        assertTrue(arSummary.contains("Age=غير مذكور"))
        assertTrue(arSummary.contains("Sex=ذكر"))
        assertTrue(arSummary.contains("لم يُفحص"))
        assertTrue(arSummary.contains("سلبي"))
    }

    @Test
    fun clinicalCaseInput_emptyInputHasNoMeaningfulInput() {
        val empty = ClinicalCaseInput()
        assertFalse(empty.hasMeaningfulInput())
        assertEquals("", empty.buildDeidentifiedSummaryText())
    }

    @Test
    fun labGroups_countAndSummaryIncludeOnlyFilledFields() {
        val input = ClinicalCaseInput(
            labHbGdL = "11.4",
            labWbcKUl = "14.2",
            labSodiumMeqL = "136",
            labCreatinineMgDl = "1.8",
            labCrpMgL = "88",
            labInr = "1.3",
            labTroponinNgL = "42",
            labGlucoseMgDl = "145",
            labBloodCulture = "Pending at 24h",
            labAltUL = "55"
        )
        val counts = input.labGroupFilledCounts()
        assertEquals(9, LabGroupKey.entries.size)
        assertEquals(2, counts[LabGroupKey.CBC])
        assertEquals(1, counts[LabGroupKey.ELECTROLYTES])
        assertEquals(1, counts[LabGroupKey.RENAL])
        assertEquals(1, counts[LabGroupKey.LIVER])
        assertEquals(1, counts[LabGroupKey.INFLAMMATORY])
        assertEquals(1, counts[LabGroupKey.COAGULATION])
        assertEquals(1, counts[LabGroupKey.CARDIAC])
        assertEquals(1, counts[LabGroupKey.METABOLIC])
        assertEquals(1, counts[LabGroupKey.MICROBIOLOGY])

        val labsSummary = input.buildFilledLabsSummary()
        assertTrue(labsSummary.contains("Hb: 11.4 g/dL"))
        assertTrue(labsSummary.contains("Creatinine: 1.8 mg/dL"))
        assertFalse(labsSummary.contains("Platelets"))
        assertFalse(labsSummary.contains("Potassium"))
    }

    @Test
    fun clinicalErrorMapper_mapsAllCategoriesInEnglishAndArabic() {
        val quotaErr = IllegalStateException("HTTP 429 RESOURCE_EXHAUSTED quota exceeded")
        assertEquals(ClinicalErrorMapper.ErrorCategory.QUOTA_RATE_LIMIT, ClinicalErrorMapper.classify(quotaErr))
        assertEquals("Free limit reached. Wait about a minute, then try once.", ClinicalErrorMapper.mapAiError(quotaErr, false))
        assertTrue(ClinicalErrorMapper.mapAiError(quotaErr, true).contains("دقيقة"))

        val appCheckErr = IllegalStateException("App Check attestation token rejected (403)")
        assertEquals(ClinicalErrorMapper.ErrorCategory.APP_CHECK, ClinicalErrorMapper.classify(appCheckErr))
        assertTrue(ClinicalErrorMapper.mapAiError(appCheckErr, false).contains("App Check"))
        assertTrue(ClinicalErrorMapper.mapAiError(appCheckErr, true).contains("App Check"))

        val netErr = SocketTimeoutException("timed out")
        assertEquals(ClinicalErrorMapper.ErrorCategory.NETWORK, ClinicalErrorMapper.classify(netErr))
        assertTrue(ClinicalErrorMapper.mapAiError(netErr, false).contains("Network", ignoreCase = true))

        val permErr = SecurityException("PERMISSION_DENIED: Missing or insufficient permissions")
        assertEquals(ClinicalErrorMapper.ErrorCategory.PERMISSION_AUTH, ClinicalErrorMapper.classify(permErr))
        assertTrue(ClinicalErrorMapper.mapSaveError(permErr, false).contains("Firestore permissions"))
        assertTrue(ClinicalErrorMapper.mapSaveError(permErr, true).contains("Firestore"))

        val unknownErr = RuntimeException("Unexpected parser edge case")
        assertEquals(ClinicalErrorMapper.ErrorCategory.UNKNOWN, ClinicalErrorMapper.classify(unknownErr))
        assertTrue(ClinicalErrorMapper.mapAiError(unknownErr, false).contains("could not be completed"))
        assertTrue(ClinicalErrorMapper.mapAiError(unknownErr, true).contains("تعذر"))
    }

    @Test
    fun clinicalErrorMapper_coversLocalTimeoutServerPriorityAndStrictNetwork() {
        // 60-second local timeout maps to LOCAL_TIMEOUT (not NETWORK) in EN & AR
        val localTimeoutErr = IllegalStateException("AI analysis timed out after 60 seconds. Please retry.")
        assertEquals(ClinicalErrorMapper.ErrorCategory.LOCAL_TIMEOUT, ClinicalErrorMapper.classify(localTimeoutErr))
        val timeoutEn = ClinicalErrorMapper.mapAiError(localTimeoutErr, false)
        val timeoutAr = ClinicalErrorMapper.mapAiError(localTimeoutErr, true)
        assertTrue(timeoutEn.contains("60 seconds"))
        assertTrue(timeoutEn.contains("load") || timeoutEn.contains("quota"))
        assertTrue(timeoutAr.contains("60"))

        // HTTP 5xx and server errors checked before network (even "504 Gateway Timeout")
        val http503 = AcademicHttpException(503, "HTTP 503 from api.semanticscholar.org")
        val gatewayTimeout = RuntimeException("504 Gateway Timeout from upstream")
        val serverErr = IllegalStateException("500 Internal Server Error")
        assertEquals(ClinicalErrorMapper.ErrorCategory.SERVER_ERROR, ClinicalErrorMapper.classify(http503))
        assertEquals(ClinicalErrorMapper.ErrorCategory.SERVER_ERROR, ClinicalErrorMapper.classify(gatewayTimeout))
        assertEquals(ClinicalErrorMapper.ErrorCategory.SERVER_ERROR, ClinicalErrorMapper.classify(serverErr))
        assertTrue(ClinicalErrorMapper.mapAiError(http503, false).contains("5xx"))
        assertTrue(ClinicalErrorMapper.mapAiError(http503, true).contains("الخادم"))

        // True network exceptions stay NETWORK
        assertEquals(ClinicalErrorMapper.ErrorCategory.NETWORK, ClinicalErrorMapper.classify(UnknownHostException("eutils.ncbi.nlm.nih.gov")))
        assertEquals(ClinicalErrorMapper.ErrorCategory.NETWORK, ClinicalErrorMapper.classify(SocketTimeoutException("connect timed out")))
        assertEquals(ClinicalErrorMapper.ErrorCategory.NETWORK, ClinicalErrorMapper.classify(ConnectException("Failed to connect")))

        // Plain IOException and vague substrings go to UNKNOWN
        val plainIo = IOException("local file stream closed")
        val vagueNetwork = RuntimeException("unexpected network setting")
        val vagueTimeout = IllegalStateException("custom timeout policy mismatch")
        val vagueOffline = IllegalArgumentException("offline mode flag invalid")
        assertEquals(ClinicalErrorMapper.ErrorCategory.UNKNOWN, ClinicalErrorMapper.classify(plainIo))
        assertEquals(ClinicalErrorMapper.ErrorCategory.UNKNOWN, ClinicalErrorMapper.classify(vagueNetwork))
        assertEquals(ClinicalErrorMapper.ErrorCategory.UNKNOWN, ClinicalErrorMapper.classify(vagueTimeout))
        assertEquals(ClinicalErrorMapper.ErrorCategory.UNKNOWN, ClinicalErrorMapper.classify(vagueOffline))
        assertTrue(ClinicalErrorMapper.mapAiError(plainIo, false).contains("could not be completed"))
    }

    @Test
    fun homeAndAuthDatabaseCounts_areDerivedFromSourceListsNotHardcoded() {
        val fiveSources = listOf("PubMed", "Europe PMC", "OpenAlex", "Crossref", "DOAJ")
        val sevenSources = HospitalConfig().enabledSources

        assertTrue(formatIndexedDatabasesTitle(fiveSources, false).startsWith("5 "))
        assertTrue(formatIndexedDatabasesTitle(sevenSources, false).startsWith("7 "))
        assertTrue(formatIndexedDatabasesTitle(fiveSources, true).startsWith("5 "))
        assertTrue(formatIndexedDatabasesDesc(fiveSources, false).contains("DOAJ"))
        assertFalse(formatIndexedDatabasesDesc(fiveSources, false).contains("Unpaywall"))

        val config5 = HospitalConfig(enabledSources = fiveSources)
        val config7 = HospitalConfig(enabledSources = sevenSources)
        val feed3 = HomeJournalFeed(latestWindowDays = 30, latestSourcesQueried = 3, sectionSourcesQueried = mapOf(0 to 3))
        val feed2 = HomeJournalFeed(latestWindowDays = 90, latestSourcesQueried = 2, sectionSourcesQueried = mapOf(0 to 2))

        val msg5 = HomeFeedCopy.emptyHealthySectionMessage(feed3, 0, HomeFeedCopy.discoverDatabasesCount(config5), false)
        val msg7 = HomeFeedCopy.emptyHealthySectionMessage(feed3, 0, HomeFeedCopy.discoverDatabasesCount(config7), false)
        assertTrue(msg5.contains("3 sources Home queried"))
        assertTrue(msg5.contains("all 5 databases"))
        assertTrue(msg7.contains("all 7 databases"))

        val summary90 = HomeFeedCopy.queriedAndWindowSummary(feed2, 0, HomeFeedCopy.discoverDatabasesCount(config5), false)
        assertTrue(summary90.contains("last 90 days"))
        assertTrue(summary90.contains("Home queried 2 sources"))
        assertTrue(summary90.contains("5 total in Discover"))
    }

    @Test
    fun buildClinicalQuery_transformsMechanicalVentilationAndArdsIntoBooleanTitleAbstract() {
        val transformed = com.example.data.remote.MultiDatabaseSearchService.buildClinicalQuery(
            "mechanical ventilation and ards"
        )
        assertTrue(transformed.contains("\"mechanical ventilation\"[Title/Abstract]"))
        assertTrue(transformed.contains(" AND "))
        assertTrue(transformed.contains("\"ards\"[Title/Abstract]"))
        assertTrue(transformed.contains("\"acute respiratory distress syndrome\"[Title/Abstract]"))

        // Also preserves explicit PubMed Practice Guideline [pt] filter suffix
        val withGuidelinePt = com.example.data.remote.MultiDatabaseSearchService.buildClinicalQuery(
            "(mechanical ventilation and ards) AND (\"Practice Guideline\"[pt] OR \"Guideline\"[pt])"
        )
        assertTrue(withGuidelinePt.contains("\"mechanical ventilation\"[Title/Abstract]"))
        assertTrue(withGuidelinePt.contains("\"Practice Guideline\"[pt]"))
    }

    @Test
    fun bm25fAndRecencyRanking_ranksExactRecentClinicalMatchAboveOlderOrPartial_andFiltersOutIrrelevant() {
        val exactRecent = com.example.domain.model.ResearchArticle(
            articleKey = "exact_2026",
            title = "Mechanical Ventilation and ARDS Lung-Protective Driving Pressure Trial",
            authors = "Al-Anhar ICU Trialists",
            abstractText = "In patients with acute respiratory distress syndrome (ARDS), mechanical ventilation with low tidal volume reduces mortality.",
            journal = "Intensive Care Medicine",
            publicationDate = "2026-02-15",
            keywords = listOf("mechanical ventilation", "ARDS")
        )
        val partialOlder = com.example.domain.model.ResearchArticle(
            articleKey = "partial_2018",
            title = "Noninvasive Respiratory Support in Ward Patients",
            authors = "Clinical Group",
            abstractText = "General review mentioning mechanical ventilation briefly in postoperative recovery.",
            journal = "General Medicine",
            publicationDate = "2018-05-10",
            keywords = listOf("postoperative")
        )
        val irrelevantDistant = com.example.domain.model.ResearchArticle(
            articleKey = "irrelevant_derm",
            title = "Topical Emollients in Pediatric Atopic Dermatitis",
            authors = "Derm Group",
            abstractText = "Randomized study of skin hydration and topical ointment in outpatient dermatology.",
            journal = "Dermatology Quarterly",
            publicationDate = "2026-01-20",
            keywords = listOf("dermatology", "eczema")
        )

        val query = "mechanical ventilation and ards"
        val scoreExact = com.example.data.remote.MultiDatabaseSearchService.computeBm25fAndRecencyScore(exactRecent, query)
        val scorePartial = com.example.data.remote.MultiDatabaseSearchService.computeBm25fAndRecencyScore(partialOlder, query)
        val scoreIrrelevant = com.example.data.remote.MultiDatabaseSearchService.computeBm25fAndRecencyScore(irrelevantDistant, query)

        assertTrue("Exact recent match must outscore partial older match", scoreExact > scorePartial)
        assertEquals("Irrelevant distant article must score 0.0", 0.0, scoreIrrelevant, 0.0001)

        val ranked = com.example.data.remote.MultiDatabaseSearchService.rankAndFilterByBm25f(
            listOf(irrelevantDistant, partialOlder, exactRecent),
            query
        )
        assertEquals(2, ranked.size)
        assertEquals("exact_2026", ranked.first().articleKey)
        assertFalse("Irrelevant article must be filtered out", ranked.any { it.articleKey == "irrelevant_derm" })
    }

    @Test
    fun level4LocalClinicalAnalysis_linksAbgSafetyScreenerAndCockcroftGaultRenalDosing() {
        val caseInput = ClinicalCaseInput(
            ageYears = "68",
            sex = PatientSex.MALE,
            chiefComplaint = "Septic shock and severe ARDS on mechanical ventilation",
            preliminaryDiagnosis = "Septic Shock with ARDS",
            spo2Percent = "84",
            mapMmHg = "56",
            abgPh = "7.18",
            paco2MmHg = "58",
            pao2MmHg = "62",
            fio2Fraction = "0.80",
            lactateMmolL = "4.6",
            labCreatinineMgDl = "2.4"
        )
        val result = com.example.data.repository.AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis(
            caseInput = caseInput,
            evidenceRefs = emptyList(),
            isArabic = false
        )
        assertTrue(result.providerLabel.contains("Level-4"))
        assertTrue(result.availableInformationSummary.contains("CrCl"))
        assertTrue(result.availableInformationSummary.contains("PaO2/FiO2"))
        assertTrue(result.establishedMedicalEvidence.contains("Norepinephrine") || result.establishedMedicalEvidence.contains("Meropenem"))
        assertTrue(result.aiEducationalInterpretation.contains("ClinicalSafetyScreener"))
        assertTrue(result.aiEducationalInterpretation.contains("ClinicalDosageEngine"))
        assertTrue(result.aiEducationalInterpretation.contains("drug_registry.json"))
    }

    @Test
    fun expandAndBuildClinicalQuery_expandsArabicAndEnglishDiseasesToStandardMeshAndTitleAbstract() {
        val diabetesAr = com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery("مرض السكري")
        assertTrue(diabetesAr.contains("\"Diabetes Mellitus\"[MeSH Terms]"))
        assertTrue(diabetesAr.contains("\"diabetes mellitus\"[Title/Abstract]"))

        val asthmaAr = com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery("الربو")
        assertTrue(asthmaAr.contains("\"Asthma\"[MeSH Terms]"))
        assertTrue(asthmaAr.contains("\"asthma\"[Title/Abstract]"))

        val asthmaEn = com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery("asthma")
        assertTrue(asthmaEn.contains("\"Asthma\"[MeSH Terms]"))

        val sepsisAr = com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery("إنتان")
        assertTrue(sepsisAr.contains("\"Sepsis\"[MeSH Terms]"))

        val respFailureAr = com.example.data.remote.MultiDatabaseSearchService.expandAndBuildClinicalQuery("فشل تنفسي")
        assertTrue(respFailureAr.contains("\"Respiratory Insufficiency\"[MeSH Terms]"))

        val translatedToEn = com.example.data.remote.MultiDatabaseSearchService.translateArabicToEnglishClinicalTerms("مرض السكري والربو")
        assertTrue(translatedToEn.contains("diabetes mellitus"))
        assertTrue(translatedToEn.contains("asthma"))
    }

    @Test
    fun phase6_googleDriveUrlResolver_citations_andBooksGlobalReviewsQuery() {
        val driveFileUrl = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz123456/view?usp=sharing"
        val resolvedFileUrl = com.example.data.remote.PdfDownloadService.resolveGoogleDriveAndDirectPdfUrl(driveFileUrl)
        assertEquals(
            "https://drive.google.com/uc?export=download&id=1AbCdEfGhIjKlMnOpQrStUvWxYz123456",
            resolvedFileUrl
        )

        val driveOpenUrl = "https://drive.google.com/open?id=9ZyXwVuTsRqPoNmLkJiHgFeDcBa"
        val resolvedOpenUrl = com.example.data.remote.PdfDownloadService.resolveGoogleDriveAndDirectPdfUrl(driveOpenUrl)
        assertEquals(
            "https://drive.google.com/uc?export=download&id=9ZyXwVuTsRqPoNmLkJiHgFeDcBa",
            resolvedOpenUrl
        )

        val bookArticle = com.example.domain.model.ResearchArticle(
            articleKey = "statpearls_ards_2026",
            title = "Acute Respiratory Distress Syndrome",
            authors = "Diamond M, Peniston HL, Sanghavi DK",
            journal = "StatPearls [Internet]",
            publicationDate = "2026-01-15",
            abstractText = "NCBI Bookshelf StatPearls chapter on ARDS and mechanical ventilation.",
            doi = "10.1001/statpearls.ards.2026",
            pmid = "28613773",
            publicationType = "Book and Documents"
        )

        val badge = com.example.data.remote.MultiDatabaseSearchService.classifyEvidenceBadge(bookArticle)
        assertEquals(com.example.data.remote.EvidenceBadgeType.MEDICAL_BOOK_CHAPTER, badge)

        val booksQuery = com.example.data.remote.MultiDatabaseSearchService.buildBooksAndGlobalReviewsQuery("الربو")
        assertTrue(booksQuery.contains("\"Asthma\"[MeSH Terms]"))
        assertTrue(booksQuery.contains("\"Book and Documents\"[pt]"))
        assertTrue(booksQuery.contains("\"Systematic Review\"[pt]"))

        val vancouver = com.example.data.remote.PdfDownloadService.formatCitation(
            bookArticle,
            com.example.data.remote.CitationStyle.VANCOUVER
        )
        val ama = com.example.data.remote.PdfDownloadService.formatCitation(
            bookArticle,
            com.example.data.remote.CitationStyle.AMA
        )
        val apaBibtex = com.example.data.remote.PdfDownloadService.formatCitation(
            bookArticle,
            com.example.data.remote.CitationStyle.APA_BIBTEX
        )
        assertTrue(vancouver.contains("Diamond M, Peniston HL, Sanghavi DK. Acute Respiratory Distress Syndrome."))
        assertTrue(vancouver.contains("PMID: 28613773."))
        assertTrue(ama.contains("Published 2026."))
        assertTrue(apaBibtex.contains("@article{"))
        assertTrue(apaBibtex.contains("doi = {10.1001/statpearls.ards.2026}"))
    }
}


