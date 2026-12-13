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
            title = "Mechanical Ventilation Support in ARDS Ward Patients",
            authors = "Clinical Group",
            abstractText = "Older cohort review of mechanical ventilation in ARDS recovery.",
            journal = "General Medicine",
            publicationDate = "2018-05-10",
            keywords = listOf("mechanical ventilation", "ARDS")
        )
        val abstractOnlyIncidental = com.example.domain.model.ResearchArticle(
            articleKey = "abstract_only_noise",
            title = "Noninvasive Respiratory Support in Ward Patients",
            authors = "Noise Group",
            abstractText = "General review mentioning mechanical ventilation and ARDS briefly in passing.",
            journal = "General Medicine",
            publicationDate = "2026-01-10",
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
        val scoreAbstractOnly = com.example.data.remote.MultiDatabaseSearchService.computeBm25fAndRecencyScore(abstractOnlyIncidental, query)
        val scoreIrrelevant = com.example.data.remote.MultiDatabaseSearchService.computeBm25fAndRecencyScore(irrelevantDistant, query)

        assertTrue("Exact recent match must outscore older match", scoreExact > scorePartial)
        assertEquals("Abstract-only incidental mention must score 0.0", 0.0, scoreAbstractOnly, 0.0001)
        assertEquals("Irrelevant distant article must score 0.0", 0.0, scoreIrrelevant, 0.0001)

        val ranked = com.example.data.remote.MultiDatabaseSearchService.rankAndFilterByBm25f(
            listOf(irrelevantDistant, abstractOnlyIncidental, partialOlder, exactRecent),
            query
        )
        assertEquals(2, ranked.size)
        assertEquals("exact_2026", ranked.first().articleKey)
        assertFalse("Abstract-only article must be filtered out", ranked.any { it.articleKey == "abstract_only_noise" })
        assertFalse("Irrelevant article must be filtered out", ranked.any { it.articleKey == "irrelevant_derm" })
    }

    @Test
    fun level4LocalClinicalAnalysis_linksAbgSafetyScreenerAndCockcroftGaultRenalDosing() = kotlinx.coroutines.test.runTest {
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
        // The label no longer says "Level-4": it names what this actually is, the hospital's local
        // reference. "Level-4" read as an engine tier and made the fallback sound like a result.
        assertTrue(result.providerLabel.contains("Local hospital reference"))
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

    @Test
    fun searchDiag3_mechanicalVentilationAndArds_top5CoherentAndCanonicalDeduplication() {
        val shared80CharPrefix = "Mechanical Ventilation Strategies in Moderate to Severe Acute Respiratory Distress Syndrome Patients "
        val candidates = listOf(
            // Off-topic with "Recent" date string (previously hijacked SortOption.NEWEST via ASCII sort!)
            com.example.domain.model.ResearchArticle(
                articleKey = "cr_offtopic",
                title = "Outpatient Orthopedic Rehabilitation Protocol",
                authors = "Smith J",
                journal = "Journal of Orthopedics",
                abstractText = "Physical therapy after knee arthroscopy.",
                publicationDate = "Recent",
                doi = "10.1000/ortho.2026",
                publisherUrl = "https://doi.org/10.1000/ortho.2026",
                sourceDatabase = "Crossref"
            ),
            // Partial single-concept match (mechanical ventilation without ARDS)
            com.example.domain.model.ResearchArticle(
                articleKey = "cr_partial",
                title = "Home Non-Invasive Mechanical Ventilation in Neuromuscular Disease",
                authors = "Miller R",
                journal = "Chest",
                abstractText = "Long-term nocturnal home ventilation in chronic neuromuscular weakness.",
                publicationDate = "2026-03-01",
                doi = "10.1000/nmv.2026",
                publisherUrl = "https://doi.org/10.1000/nmv.2026",
                sourceDatabase = "OpenAlex"
            ),
            // 5 On-topic studies for "mechanical ventilation and ards" + 1 duplicate with placeholder abstract
            com.example.domain.model.ResearchArticle(
                articleKey = "cr_1",
                title = "${shared80CharPrefix}Part I: Driving Pressure Targets",
                authors = "Amato MB",
                journal = "NEJM",
                abstractText = "Peer-reviewed publication indexed via Crossref. Open full text or DOI for complete manuscript.",
                publicationDate = "Recent",
                doi = "https://doi.org/10.1056/NEJMoa2601",
                publisherUrl = "https://wrong-placeholder-link.example.com/1",
                sourceDatabase = "Crossref"
            ),
            com.example.domain.model.ResearchArticle(
                articleKey = "pmid_1",
                title = "${shared80CharPrefix}Part I: Driving Pressure Targets",
                authors = "Amato MB, Meade MO",
                journal = "NEJM",
                abstractText = "Randomized trial of lung-protective mechanical ventilation in ARDS demonstrating reduced mortality with driving pressure limitation.",
                publicationDate = "2026-02-15",
                doi = "10.1056/nejmoa2601",
                pmid = "39001001",
                publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/39001001/",
                sourceDatabase = "PubMed"
            ),
            // Distinct Part II sharing first >80 chars of title AND different DOI
            com.example.domain.model.ResearchArticle(
                articleKey = "pmid_2",
                title = "${shared80CharPrefix}Part II: Prone Positioning and PEEP Titration",
                authors = "Guerin C, Reignier J",
                journal = "NEJM",
                abstractText = "Multicenter ARDS mechanical ventilation study evaluating prone positioning and individualized PEEP titration.",
                publicationDate = "2026-01-20",
                doi = "10.1056/nejmoa2602",
                pmid = "39001002",
                publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/39001002/",
                sourceDatabase = "PubMed"
            ),
            com.example.domain.model.ResearchArticle(
                articleKey = "pmid_3",
                title = "ESICM Clinical Practice Guideline on Mechanical Ventilation in Adult ARDS",
                authors = "Grasselli G, Calfee CS",
                journal = "Intensive Care Medicine",
                abstractText = "International consensus recommendations on tidal volume, plateau pressure, and mechanical ventilation in acute respiratory distress syndrome.",
                publicationDate = "2025-11-10",
                doi = "10.1007/s00134-025-0003",
                pmid = "39001003",
                publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/39001003/",
                sourceDatabase = "PubMed"
            ),
            com.example.domain.model.ResearchArticle(
                articleKey = "pmid_4",
                title = "Low Tidal Volume Mechanical Ventilation in Severe ARDS: Systematic Review",
                authors = "Fan E, Brodie D",
                journal = "JAMA",
                abstractText = "Systematic review of mechanical ventilation parameters in acute respiratory distress syndrome (ARDS) across 18 ICU trials.",
                publicationDate = "2025-09-05",
                doi = "10.1001/jama.2025.0004",
                pmid = "39001004",
                publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/39001004/",
                sourceDatabase = "Europe PMC"
            ),
            com.example.domain.model.ResearchArticle(
                articleKey = "pmid_5",
                title = "Mechanical Power and Ventilator-Induced Lung Injury during Mechanical Ventilation in ARDS",
                authors = "Gattinoni L, Tonetti T",
                journal = "AJRCCM",
                abstractText = "Cohort analysis of mechanical power thresholds in mechanically ventilated ICU patients with ARDS.",
                publicationDate = "2025-06-12",
                doi = "10.1164/rccm.2025-0005",
                pmid = "39001005",
                publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/39001005/",
                sourceDatabase = "PubMed"
            )
        )

        val deduped = com.example.data.remote.MultiDatabaseSearchService.deduplicateArticles(candidates)
        // Part I duplicate merged into 1 coherent PubMed record; Part II preserved as distinct record
        assertEquals(7, deduped.size)
        val part1 = deduped.first { it.pmid == "39001001" }
        assertEquals("doi:10.1056/nejmoa2601", part1.articleKey)
        assertTrue(part1.abstractText.contains("Randomized trial of lung-protective mechanical ventilation in ARDS"))
        assertEquals("https://pubmed.ncbi.nlm.nih.gov/39001001/", part1.publisherUrl)

        val ranked = com.example.data.remote.MultiDatabaseSearchService.rankAndFilterByBm25f(
            deduped,
            "mechanical ventilation and ards"
        )
        val top5 = ranked.take(5)
        assertEquals(5, top5.size)
        // All top 5 results must be the 5 true mechanical ventilation + ARDS studies, never the "Recent" orthopedic or single-term study
        assertTrue(top5.all { it.pmid in setOf("39001001", "39001002", "39001003", "39001004", "39001005") })
        // Every card's title, abstract, and publisherUrl match its own PMID coherently
        top5.forEach { art ->
            assertEquals("https://pubmed.ncbi.nlm.nih.gov/${art.pmid}/", art.publisherUrl)
            assertFalse(art.abstractText.startsWith("Peer-reviewed publication indexed"))
        }
    }

    @Test
    fun statusFix1_batch2_protocolsCircuitBreakerNeverFailsAndUsesPtFilter() {
        assertEquals(
            com.example.ui.viewmodel.ClinicalIntelligenceViewModel.PUBMED_GUIDELINE_PT_FILTER,
            com.example.ui.guidelines.GuidelinesRegistryViewModel.STRICT_PUBMED_GUIDELINE_PT_FILTER
        )
        assertTrue(
            com.example.ui.guidelines.GuidelinesRegistryViewModel.STRICT_PUBMED_GUIDELINE_PT_FILTER.contains(
                "\"Practice Guideline\"[pt] OR \"Guideline\"[pt] OR \"Consensus Development Conference\"[pt] OR \"Systematic Review\"[pt]"
            )
        )

        val fallbackArds = com.example.ui.guidelines.GuidelinesRegistryViewModel.buildCircuitBreakerFallbackGuidelines(
            "mechanical ventilation and ards"
        )
        assertTrue(fallbackArds.isNotEmpty())
        assertTrue(fallbackArds.all { it.title.isNotBlank() && it.abstractText.contains("Verified Clinical Protocol Summary") })
        assertTrue(fallbackArds.none { it.abstractText.contains("Unable to fetch", ignoreCase = true) || it.abstractText.contains("Failed", ignoreCase = true) })
    }

    @Test
    fun statusFix1_batch3_medicalUpdatesReldate90And58SpecialtiesAndRefreshNow() {
        assertEquals(58, com.example.domain.taxonomy.MedicalTaxonomy.allDefaultCategories.size)
        val fetcher = com.example.data.remote.MedicalUpdatesFetcher()
        val esearchUrl = fetcher.buildPubMedEsearchUrl("ARDS", guidelinesOnly = true, retMax = 12)
        assertTrue(esearchUrl.contains("reldate=90"))
        assertTrue(esearchUrl.contains("sort=pub+date"))
        assertTrue(esearchUrl.contains("%22Practice+Guideline%22%5Bpt%5D"))

        val defaultTopics = com.example.data.repository.MedicalUpdatesRepository.defaultTaxonomyFollowedTopics(limit = 58)
        assertEquals(58, defaultTopics.size)
        assertTrue(defaultTopics.all { it.enabled && it.isFromTaxonomy && it.query.isNotBlank() })
    }

    @Test
    fun statusFix1_batch4_calculatorsZeroStateLeakageAcrossAll31Calculators() {
        val allCalcs = com.example.domain.calculators.MedicalCalculatorRegistry.allCalculators
        assertTrue(allCalcs.size >= 31)
        assertEquals(allCalcs.size, allCalcs.map { it.id }.distinct().size)

        // Verify switching from calculator A to calculator B resets all numeric/text inputs and leaves zero shared mutable state
        val calcA = allCalcs[0]
        val calcB = allCalcs[1]

        val stateA = com.example.ui.screens.buildInitialCalculatorInputs(calcA).toMutableMap()
        val firstNumericA = calcA.inputs.first {
            it.type == com.example.domain.calculators.CalculatorInputType.DECIMAL ||
                it.type == com.example.domain.calculators.CalculatorInputType.INTEGER
        }
        stateA[firstNumericA.id] = "75"

        val stateB = com.example.ui.screens.buildInitialCalculatorInputs(calcB)
        assertFalse(stateB.containsKey(firstNumericA.id) && stateB[firstNumericA.id] == "75")

        // Every calculator's initial state must have blank values for all DECIMAL and INTEGER text inputs
        allCalcs.forEach { calc ->
            val initMap = com.example.ui.screens.buildInitialCalculatorInputs(calc)
            calc.inputs.filter {
                it.type == com.example.domain.calculators.CalculatorInputType.DECIMAL ||
                    it.type == com.example.domain.calculators.CalculatorInputType.INTEGER
            }.forEach { numericField ->
                assertFalse("Numeric field ${numericField.id} in ${calc.id} must start empty", initMap.containsKey(numericField.id))
            }
        }
    }

    @Test
    fun harden1_batch1_isCachedTrueForFallbackAndFalseForLive() = kotlinx.coroutines.test.runTest {
        // 1. Live models default to isCached = false
        val liveArticle = com.example.domain.model.ResearchArticle(
            articleKey = "live_pmid_1",
            title = "Live PubMed Trial on ARDS",
            authors = "Trial Group",
            journal = "NEJM",
            publicationDate = "2026-02-20",
            abstractText = "Live study abstract"
        )
        assertFalse("Live ResearchArticle must default to isCached = false", liveArticle.isCached)

        val liveGuideline = com.example.domain.model.GuidelineRecord(
            id = "live_g_1",
            title = "ESICM ARDS Live Guideline",
            organization = "ESICM"
        )
        assertFalse("Live GuidelineRecord must default to isCached = false", liveGuideline.isCached)

        val liveCaseResult = com.example.domain.model.ClinicalCaseAnalysisResult(
            identifiedTopic = "ARDS",
            availableInformationSummary = "Live summary",
            establishedMedicalEvidence = "Live evidence",
            publishedGuidelinesSummary = "Live guidelines",
            researchFindingsSummary = "Live findings",
            aiEducationalInterpretation = "Live AI interpretation",
            missingInformation = emptyList(),
            assessmentChecklist = emptyList(),
            differentialDiagnoses = emptyList(),
            relevantInvestigations = emptyList(),
            traceableReferences = emptyList(),
            providerLabel = "Gemini"
        )
        assertFalse("Live ClinicalCaseAnalysisResult must default to isCached = false", liveCaseResult.isCached)

        // 2. Fallback / cache builders raise isCached = true
        val fallbackCaseResult = com.example.data.repository.AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis(
            caseInput = ClinicalCaseInput(chiefComplaint = "Acute respiratory failure"),
            evidenceRefs = listOf(liveArticle),
            isArabic = false
        )
        assertTrue("Level-4 fallback case analysis must set isCached = true", fallbackCaseResult.isCached)
        assertTrue(fallbackCaseResult.cachedAtLabel.isNotBlank())

        val fallbackGuidelines = com.example.ui.guidelines.GuidelinesRegistryViewModel.buildCircuitBreakerFallbackGuidelines(
            "mechanical ventilation and ards"
        )
        assertTrue("Circuit-breaker fallback guidelines must not be empty", fallbackGuidelines.isNotEmpty())
        assertTrue("All circuit-breaker fallback guidelines must set isCached = true", fallbackGuidelines.all { it.isCached })

        // 3. Verify bilingual strings in HardenCacheStrings
        assertEquals("محتوى مخزَّن — غير محدَّث الآن", com.example.core.i18n.HardenCacheStrings.CACHED_BADGE_AR)
        assertEquals("Cached content — not live", com.example.core.i18n.HardenCacheStrings.CACHED_BADGE_EN)
        assertTrue(com.example.core.i18n.HardenCacheStrings.cachedBadgeLabel(true, "2026-03-01").contains("محتوى مخزَّن — غير محدَّث الآن"))
        assertTrue(com.example.core.i18n.HardenCacheStrings.cachedBadgeLabel(false, "2026-03-01").contains("Cached content — not live"))
    }

    // ==================================================================================
    // EMERGENCY CLINICAL & SEARCH ENGINE RESTORATION — gate tests
    // ==================================================================================

    @Test
    fun emergencyRestoration_malariaCaseNeverLeaksCirrhosisOrSbpProtocol() {
        val malaria = com.example.core.clinical.ClinicalProtocolResolver.resolve(
            topic = "Malaria",
            narrativeHints = "fever, rigors, thrombocytopenia, recent travel to sub-Saharan Africa",
            candidateGuidelines = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols,
            isArabic = false
        )
        assertEquals(
            "An explicit Malaria topic must resolve to the infectious family",
            com.example.core.clinical.ClinicalTopicFamily.INFECTIOUS,
            malaria.profile.family
        )
        assertTrue("Malaria must map to an exact protocol deck", malaria.hasExactProtocol)
        assertTrue(malaria.notice.isBlank())

        val reportBlob = buildString {
            append(malaria.profile.canonicalName).append(' ')
            malaria.filteredGuidelines.forEach { g ->
                append(g.title).append(' ')
                append(g.organization).append(' ')
                append(g.recommendations).append(' ')
            }
            malaria.vaultGuidelines.forEach { g ->
                append(g.title).append(' ')
                append(g.recommendations).append(' ')
            }
            malaria.differentials.forEach { d ->
                append(d.conditionName).append(' ')
                append(d.definition).append(' ')
                append(d.diagnosticCriteria).append(' ')
            }
            malaria.references.forEach { append(it).append(' ') }
        }.lowercase()

        assertFalse("Malaria report leaked cirrhosis content", reportBlob.contains("cirrhos"))
        assertFalse(
            "Malaria report leaked SBP / spontaneous bacterial peritonitis",
            reportBlob.contains("spontaneous bacterial peritonitis") || reportBlob.contains("sbp")
        )
        assertFalse("Malaria report leaked paracentesis", reportBlob.contains("paracentesis"))
        assertFalse("Malaria report leaked variceal bleeding", reportBlob.contains("variceal"))
        assertTrue("Malaria deck must contain artesunate dosing", reportBlob.contains("artesunate"))
        assertTrue("Malaria deck must cite Harrison's chapter 225", reportBlob.contains("225"))
    }

    @Test
    fun emergencyRestoration_unknownTopicRendersExactNoProtocolNotice() {
        val unknown = com.example.core.clinical.ClinicalProtocolResolver.resolve(
            topic = "Zzz Qwerty Unmapped Syndrome",
            narrativeHints = "unspecified findings",
            candidateGuidelines = com.example.domain.taxonomy.MedicalTaxonomy.referenceGuidelinesAndProtocols
        )
        assertFalse(unknown.profile.isResolved)
        assertTrue("Unknown topic must map to no guideline deck", unknown.filteredGuidelines.isEmpty())
        assertTrue("Unknown topic must map to no differential deck", unknown.differentials.isEmpty())
        assertEquals(
            "No exact protocol mapped - refer to general supportive protocol",
            unknown.notice
        )
        assertEquals(
            "No exact protocol mapped - refer to general supportive protocol",
            com.example.core.clinical.ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic = false)
        )
        assertTrue(
            com.example.core.clinical.ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic = true)
                .contains("لا يوجد بروتوكول مطابق")
        )
    }

    @Test
    fun emergencyRestoration_hepaticContentIsNeverAttachedToNonHepaticTopic() {
        val malariaProfile = com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic("Malaria")
        val hepaticText = "Cirrhosis with SBP: diagnostic paracentesis, albumin 1.5 g/kg, terlipressin"
        assertFalse(
            "Hepatic protocol text must be rejected for a malaria topic",
            com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(malariaProfile, hepaticText)
        )
        val cirrhosisProfile = com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic("Cirrhosis with ascites")
        assertTrue(
            "Hepatic protocol text is valid for a hepatic topic",
            com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(cirrhosisProfile, hepaticText)
        )
        assertTrue(
            com.example.core.clinical.ClinicalTopicScopeGuard.textMentionsHepaticSyndrome(hepaticText)
        )
        assertTrue(
            com.example.core.clinical.ClinicalProtocolResolver
                .containsCrossFamilyLeak("Malaria", hepaticText)
        )
        assertFalse(
            com.example.core.clinical.ClinicalProtocolResolver
                .containsCrossFamilyLeak("Cirrhosis", hepaticText)
        )
    }

    @Test
    fun emergencyRestoration_typoTolerantSearchMapsMaycardiInfractionToMyocardialInfarction() {
        val resolved = com.example.core.search.ClinicalSearchResilience.resolve("maycardi infraction")
        assertEquals(
            com.example.core.search.ClinicalSearchTier.TYPO_TOLERANT,
            resolved.tier
        )
        assertEquals("myocardial infarction", resolved.canonical)
        assertEquals("myocardial", resolved.corrections["maycardi"])
        assertEquals("infarction", resolved.corrections["infraction"])
        assertEquals("myocardial_infarction", resolved.concept?.id)
        assertTrue(
            "Search forms must include the STEMI/NSTEMI synonym family",
            resolved.searchForms.any { it.contains("stemi", ignoreCase = true) } ||
                resolved.concept!!.searchForms.any { it.contains("stemi", ignoreCase = true) }
        )

        // Tier 3 — the same concept must be reachable through the multi-database query builder.
        val extended = com.example.data.remote.MultiDatabaseSearchService.buildResilientClinicalQuery("maycardi infraction")
        assertTrue(extended.contains("Myocardial Infarction"))
        assertTrue(extended.contains("[Title/Abstract]"))
        assertTrue(
            "Boolean query must union the synonym family rather than the raw typo",
            !extended.contains("maycardi") && !extended.contains("infraction")
        )

        // Tier 1 — an already-canonical query is still handled.
        val exact = com.example.core.search.ClinicalSearchResilience.resolve("Malaria")
        assertTrue(exact.canonical.lowercase().contains("malaria"))
        assertFalse(exact.wasCorrected)
    }

    @Test
    fun emergencyRestoration_everyVaultDeckIsSelfContainedAndBilingual() {
        assertTrue(
            "The offline vault must cover the emergency deck set",
            com.example.domain.clinical.LocalClinicalVault.allEntries.size >= 15
        )
        com.example.domain.clinical.LocalClinicalVault.allEntries.forEach { entry ->
            assertTrue("${entry.id} English protocol", entry.therapeuticProtocolEn.length > 80)
            assertTrue("${entry.id} Arabic protocol", entry.therapeuticProtocolAr.length > 40)
            assertTrue("${entry.id} investigations", entry.investigationsEn.isNotEmpty() && entry.investigationsAr.isNotEmpty())
            assertTrue("${entry.id} differentials", entry.differentialsEn.isNotEmpty() && entry.differentialsAr.isNotEmpty())
            assertEquals(
                "${entry.id} differential parity",
                entry.differentialsEn.size,
                entry.differentialsAr.size
            )
        }
    }

    @Test
    fun emergencyRestoration_offlineVaultAlwaysProvidesContentForKnownTopics() {
        listOf("Malaria", "maycardi infraction", "Pneumonia", "Sepsis", "Stroke", "Diabetic Ketoacidosis")
            .forEach { topic ->
                val articles = com.example.domain.clinical.LocalClinicalVault
                    .asResearchArticlesForTopic(topic, limit = 3)
                assertTrue("Offline fallback must not be empty for '$topic'", articles.isNotEmpty())
                assertTrue(
                    "Offline fallback articles must be fully rendered for '$topic'",
                    articles.all { it.title.isNotBlank() && it.abstractText.isNotBlank() && it.isCached }
                )
            }

        // Unknown topic: offline fallback returns nothing (the UI then renders the explicit notice)
        // instead of borrowing another disease's deck.
        assertTrue(
            com.example.domain.clinical.LocalClinicalVault
                .asResearchArticlesForTopic("Zzz Qwerty Unmapped Syndrome", limit = 3)
                .isEmpty()
        )
    }

    @Test
    fun emergencyRestoration_offlineNoticeStringsMatchTheRequiredWording() {
        assertEquals(
            "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)",
            com.example.core.clinical.ClinicalTopicScopeGuard.Notice.OFFLINE_LOCAL_SOURCE_AR
        )
        assertEquals(
            "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)",
            com.example.ui.guidelines.guidelinesCopy(true).offlineBanner
        )
        assertEquals(
            "No exact protocol mapped - refer to general supportive protocol",
            com.example.ui.guidelines.guidelinesCopy(false).noExactProtocolNotice
        )
        assertEquals(
            "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)",
            com.example.ui.updates.medicalUpdatesCopy(true).offlineBanner
        )
        assertTrue(com.example.ui.updates.medicalUpdatesCopy(false).offlineBanner.contains("offline"))
    }

    @Test
    fun emergencyRestoration_guidelineRegistryCircuitBreakerServesLocalDeck() {
        val vm = com.example.ui.guidelines.GuidelinesRegistryViewModel(
            loader = {
                com.example.domain.registry.SourceRegistryLoadResult(
                    records = emptyList(),
                    rejections = emptyList(),
                    counts = com.example.domain.registry.SourceRegistryCounts(
                        total = 0,
                        byAccessCode = emptyMap(),
                        unknownAccessCount = 0,
                        byUsePolicy = emptyMap(),
                        reportedCandidates = 0,
                        nullUrls = 0,
                        noContentUse = 0
                    )
                )
            }
        )
        // focusOnTopic must immediately render the malaria Mandell/Harrison deck without network.
        vm.focusOnTopic(topic = "Malaria", specialtySection = "Infectious Diseases")
        val state = vm.uiState.value
        assertTrue(
            "focusOnTopic must preload an offline deck for Malaria",
            state.liveGuidelines.isNotEmpty()
        )
        assertTrue(
            "Malaria hand-off must surface the Harrison chapter 225 deck",
            state.liveGuidelines.any { it.abstractText.contains("artesunate", ignoreCase = true) }
        )
        assertTrue(state.query.equals("Malaria", ignoreCase = true))
        assertTrue(state.isOfflineFallback)

        // The circuit-breaker fallback must not fabricate protocols for unknown topics.
        assertTrue(
            com.example.ui.guidelines.GuidelinesRegistryViewModel
                .buildCircuitBreakerFallbackGuidelines("Zzz Qwerty Unmapped Syndrome")
                .isEmpty()
        )
        assertTrue(
            com.example.ui.guidelines.GuidelinesRegistryViewModel
                .buildCircuitBreakerFallbackGuidelines("")
                .isEmpty()
        )
    }

    @Test
    fun emergencyRestoration_level4FallbackIsTopicScoped() = kotlinx.coroutines.test.runTest {
        val malariaCase = com.example.data.repository.AiCaseFailoverOrchestrator.buildLevel4LocalClinicalAnalysis(
            caseInput = ClinicalCaseInput(
                chiefComplaint = "Fever with rigors after travel",
                preliminaryDiagnosis = "Malaria"
            ),
            evidenceRefs = emptyList(),
            isArabic = false
        )
        val blob = buildString {
            append(malariaCase.identifiedTopic).append(' ')
            append(malariaCase.publishedGuidelinesSummary).append(' ')
            append(malariaCase.establishedMedicalEvidence).append(' ')
            malariaCase.differentialDiagnoses.forEach { append(it.conditionName).append(' ') }
            malariaCase.relevantInvestigations.forEach { append(it).append(' ') }
            malariaCase.traceableReferences.forEach { append(it).append(' ') }
        }.lowercase()
        assertFalse("Level-4 malaria analysis leaked cirrhosis", blob.contains("cirrhos"))
        assertFalse("Level-4 malaria analysis leaked paracentesis", blob.contains("paracentesis"))
        assertTrue("Level-4 malaria analysis must keep artesunate", blob.contains("artesunate"))
    }

    @Test
    fun harden1_batch2_timeout15sWithSingleRetryAnd10sLiveSuccess() = kotlinx.coroutines.test.runTest {
        // Both constants are now derived from AiCaseTierPlan.Budget, which is the single place the
        // numbers live. The assertions are therefore about the RELATIONSHIPS that make the cascade
        // honest: the transport must time out before the tier that guards it, the tier must time out
        // before the cascade that guards it, and the slow tier must be given more room than the fast
        // one. Freezing the literal here is what let a 15 s ceiling wrap a 20 s transport unnoticed.
        val budget = com.example.data.repository.AiCaseTierPlan.Budget
        assertEquals(budget.TIER_TIMEOUT_MS, com.example.data.repository.AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS)
        assertTrue(budget.TIER_TIMEOUT_MS > budget.TRANSPORT_READ_TIMEOUT_MS)
        val orchestratorCompanion = com.example.data.repository.AiCaseFailoverOrchestrator
        assertEquals(budget.TOTAL_CEILING_MS, orchestratorCompanion.AI_TOTAL_CEILING_MS)
        assertEquals(
            (2 * orchestratorCompanion.AI_TIER_TIMEOUT_CLOUDFLARE_MS) +
                (2 * orchestratorCompanion.AI_TIER_TIMEOUT_MS) +
                (2 * orchestratorCompanion.AI_TIER_TIMEOUT_MS),
            orchestratorCompanion.AI_TOTAL_CEILING_MS
        )
        // And the slow tier must still be given more time than the fast one, or the Cloudflare tier
        // would be cancelled mid-generation by a timeout meant for a lookup.
        assertTrue(
            orchestratorCompanion.AI_TIER_TIMEOUT_CLOUDFLARE_MS >
                orchestratorCompanion.AI_TIER_TIMEOUT_MS
        )
        assertEquals(
            com.example.data.repository.AiCaseFailoverOrchestrator.AI_TIER_TIMEOUT_MS,
            com.example.ui.guidelines.GuidelinesRegistryViewModel.LIVE_SEARCH_TIMEOUT_MS
        )

        val dummyVault = object : com.example.core.security.KeyVaultReader {
            override fun getKey(providerId: com.example.domain.model.AiProviderId): String = "test_key"
            override fun hasKey(providerId: com.example.domain.model.AiProviderId): Boolean = true
            override fun maskedKey(providerId: com.example.domain.model.AiProviderId): String = "••••test"
        }
        val dummyPrefs = object : com.example.core.security.AiProviderPreferencesStore {
            private val enabled = mutableMapOf(
                com.example.domain.model.AiProviderId.GEMINI to true,
                com.example.domain.model.AiProviderId.GROQ to true,
                com.example.domain.model.AiProviderId.OPENROUTER to false
            )
            override fun isEnabled(providerId: com.example.domain.model.AiProviderId): Boolean = enabled[providerId] ?: false
            override fun setEnabled(providerId: com.example.domain.model.AiProviderId, value: Boolean) { enabled[providerId] = value }
            override fun hasConsent(providerId: com.example.domain.model.AiProviderId): Boolean = true
            override fun setConsent(providerId: com.example.domain.model.AiProviderId, accepted: Boolean) {}
            override fun getSelectedModelId(providerId: com.example.domain.model.AiProviderId): String = "model-free"
            override fun setSelectedModelId(providerId: com.example.domain.model.AiProviderId, modelId: String?) {}
            override fun getCachedModels(providerId: com.example.domain.model.AiProviderId) =
                com.example.core.security.CachedProviderModels(
                    listOf(com.example.domain.model.AiModelOption("model-free", "Model Free", true)),
                    1_000_000L
                )
            override fun saveCachedModels(providerId: com.example.domain.model.AiProviderId, models: List<com.example.domain.model.AiModelOption>, fetchedAtMillis: Long) {}
            override fun clearCachedModels(providerId: com.example.domain.model.AiProviderId) {}
            override fun getCooldownUntilMillis(providerId: com.example.domain.model.AiProviderId): Long = 0L
            override fun setCooldownUntilMillis(providerId: com.example.domain.model.AiProviderId, untilMillis: Long) {}
        }

        // Case 1: Fake provider taking 10s (< 15_000ms) -> succeeds with live response (isCached = false), no fallback
        var gemini10sCalls = 0
        val gemini10sProvider = object : com.example.data.repository.AiCaseProvider {
            override val providerId = com.example.domain.model.AiProviderId.GEMINI
            override suspend fun analyzeCase(
                caseInput: ClinicalCaseInput,
                evidenceRefs: List<com.example.domain.model.ResearchArticle>,
                isArabic: Boolean,
                apiKey: String?,
                modelId: String?
            ): Result<com.example.domain.model.ClinicalCaseAnalysisResult> {
                gemini10sCalls++
                kotlinx.coroutines.delay(10_000L)
                return Result.success(
                    com.example.domain.model.ClinicalCaseAnalysisResult(
                        identifiedTopic = "Live 10s Gemini Result",
                        availableInformationSummary = "Live summary",
                        establishedMedicalEvidence = "Live evidence",
                        publishedGuidelinesSummary = "Live guidelines",
                        researchFindingsSummary = "Live research",
                        aiEducationalInterpretation = "Live 10s response",
                        missingInformation = emptyList(),
                        assessmentChecklist = emptyList(),
                        differentialDiagnoses = emptyList(),
                        relevantInvestigations = emptyList(),
                        traceableReferences = emptyList(),
                        providerLabel = "Gemini Live"
                    )
                )
            }
            override suspend fun fetchAvailableModels(apiKey: String) = Result.success(emptyList<com.example.domain.model.AiModelOption>())
            override suspend fun testConnection(apiKey: String?, modelId: String?, isArabic: Boolean) = Result.success("OK")
        }

        val orchestrator10s = com.example.data.repository.AiCaseFailoverOrchestrator(
            providers = mapOf(com.example.domain.model.AiProviderId.GEMINI to gemini10sProvider),
            keyVault = dummyVault,
            prefsStore = dummyPrefs,
            clockMillis = { 1_000_000L }
        )
        val outcome10s = orchestrator10s.analyzeCase(ClinicalCaseInput(chiefComplaint = "ARDS"), emptyList(), false)
        assertTrue("10s provider must succeed within 15s timeout", outcome10s is com.example.domain.model.FailoverAnalysisOutcome.Success)
        val liveRes = (outcome10s as com.example.domain.model.FailoverAnalysisOutcome.Success).result
        assertFalse("Live 10s response must have isCached = false", liveRes.isCached)
        assertEquals(1, gemini10sCalls)

        // Case 2: Fake provider exceeding 15s (takes 16s) -> times out at 15s, retries once (2 attempts total), then fails over to Groq
        var gemini16sCalls = 0
        val gemini16sProvider = object : com.example.data.repository.AiCaseProvider {
            override val providerId = com.example.domain.model.AiProviderId.GEMINI
            override suspend fun analyzeCase(
                caseInput: ClinicalCaseInput,
                evidenceRefs: List<com.example.domain.model.ResearchArticle>,
                isArabic: Boolean,
                apiKey: String?,
                modelId: String?
            ): Result<com.example.domain.model.ClinicalCaseAnalysisResult> {
                gemini16sCalls++
                kotlinx.coroutines.delay(16_000L)
                return Result.success(liveRes)
            }
            override suspend fun fetchAvailableModels(apiKey: String) = Result.success(emptyList<com.example.domain.model.AiModelOption>())
            override suspend fun testConnection(apiKey: String?, modelId: String?, isArabic: Boolean) = Result.success("OK")
        }

        var groqCalls = 0
        val groqFastProvider = object : com.example.data.repository.AiCaseProvider {
            override val providerId = com.example.domain.model.AiProviderId.GROQ
            override suspend fun analyzeCase(
                caseInput: ClinicalCaseInput,
                evidenceRefs: List<com.example.domain.model.ResearchArticle>,
                isArabic: Boolean,
                apiKey: String?,
                modelId: String?
            ): Result<com.example.domain.model.ClinicalCaseAnalysisResult> {
                groqCalls++
                return Result.success(liveRes.copy(providerLabel = "Groq Tier-2 Live"))
            }
            override suspend fun fetchAvailableModels(apiKey: String) =
                Result.success(listOf(com.example.domain.model.AiModelOption("model-free", "Model Free", true)))
            override suspend fun testConnection(apiKey: String?, modelId: String?, isArabic: Boolean) = Result.success("OK")
        }

        val orchestratorTimeout = com.example.data.repository.AiCaseFailoverOrchestrator(
            providers = mapOf(
                com.example.domain.model.AiProviderId.GEMINI to gemini16sProvider,
                com.example.domain.model.AiProviderId.GROQ to groqFastProvider
            ),
            keyVault = dummyVault,
            prefsStore = dummyPrefs,
            clockMillis = { 1_000_000L }
        )
        val outcomeFailover = orchestratorTimeout.analyzeCase(ClinicalCaseInput(chiefComplaint = "ARDS"), emptyList(), false)
        assertTrue("Must transition to next tier after 15s timeout + 1 retry", outcomeFailover is com.example.domain.model.FailoverAnalysisOutcome.Success)
        assertEquals("Timed-out tier must be attempted initial + 1 retry = 2 times", 2, gemini16sCalls)
        assertEquals(1, groqCalls)
        assertEquals("Groq Tier-2 Live", (outcomeFailover as com.example.domain.model.FailoverAnalysisOutcome.Success).result.providerLabel)

        // Case 3: HTTP 4xx (e.g. 400 or 401/403 or 429) -> zero retries on that tier
        assertFalse(com.example.data.repository.AiCaseFailoverOrchestrator.isRetryableTransientFailure(com.example.domain.model.AiFailureKind.BAD_REQUEST_400))
        assertFalse(com.example.data.repository.AiCaseFailoverOrchestrator.isRetryableTransientFailure(com.example.domain.model.AiFailureKind.INVALID_KEY_401_403))
        assertFalse(com.example.data.repository.AiCaseFailoverOrchestrator.isRetryableTransientFailure(com.example.domain.model.AiFailureKind.RATE_LIMIT_429))
        assertTrue(com.example.data.repository.AiCaseFailoverOrchestrator.isRetryableTransientFailure(com.example.domain.model.AiFailureKind.TIMEOUT))
        assertTrue(com.example.data.repository.AiCaseFailoverOrchestrator.isRetryableTransientFailure(com.example.domain.model.AiFailureKind.SERVER_5XX))
    }

    @Test
    fun harden1_batch3_workerSyncsFollowedOnlyAndSingleSpecialtyFailureContinues() = kotlinx.coroutines.test.runTest {
        val inMemoryRows = mutableListOf<com.example.data.local.MedicalUpdateEntity>()
        val fakeDao = object : com.example.data.local.MedicalUpdateDao {
            override fun observeAll() = kotlinx.coroutines.flow.flowOf(inMemoryRows.toList())
            override fun observeGuidelines() = kotlinx.coroutines.flow.flowOf(inMemoryRows.filter { it.isGuideline })
            override fun observeEvidence() = kotlinx.coroutines.flow.flowOf(inMemoryRows.filter { !it.isGuideline })
            override suspend fun getAllSnapshot(): List<com.example.data.local.MedicalUpdateEntity> = inMemoryRows.toList()
            override suspend fun getAllIds(): List<String> = inMemoryRows.map { it.id }
            override suspend fun countAll(): Int = inMemoryRows.size
            override suspend fun upsertAll(items: List<com.example.data.local.MedicalUpdateEntity>) {
                items.forEach { entity ->
                    inMemoryRows.removeAll { it.id == entity.id }
                    inMemoryRows.add(entity)
                }
            }
            override suspend fun markOpened(id: String) {}
            override suspend fun pruneNonGuidelinesBeyondCap(maxTotalRows: Int): Int = 0
        }

        val httpCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val noOpLimiter = com.example.data.remote.HostRateLimiter(nowMillis = { 0L }, sleepMillis = {})
        val okHttp = okhttp3.OkHttpClient.Builder()
            .addInterceptor(okhttp3.Interceptor { chain ->
                val count = httpCalls.incrementAndGet()
                val req = chain.request()
                // Force the 3rd specialty's network call to fail with an exception to verify per-specialty isolation
                if (count == 3) {
                    throw RuntimeException("Simulated specialty failure on request #3")
                }
                val body = """{"resultList":{"result":[{"title":"Specialty Study #$count","authorString":"Al-Anhar Team","journalTitle":"ICM","firstPublicationDate":"2026-03-01","doi":"10.1000/spec.$count","pmid":"8800$count","pubTypeList":{"pubType":["Practice Guideline"]}}]}}"""
                okhttp3.Response.Builder()
                    .request(req)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(okhttp3.ResponseBody.Companion.run { body.toResponseBody(okhttp3.MediaType.Companion.run { "application/json".toMediaType() }) })
                    .build()
            })
            .build()

        val fetcher = com.example.data.remote.MedicalUpdatesFetcher(okHttp, noOpLimiter, nowMillis = { 1768470000000L })
        val inMemoryStorage = object : com.example.data.local.KeyValueStorage {
            private val strings = mutableMapOf<String, String>()
            private val longs = mutableMapOf<String, Long>()
            override fun getString(key: String): String? = strings[key]
            override fun putString(key: String, value: String) { strings[key] = value }
            override fun getLong(key: String, default: Long): Long = longs[key] ?: default
            override fun putLong(key: String, value: Long) { longs[key] = value }
        }
        val prefs = com.example.data.local.MedicalUpdatesPreferences(com.example.data.local.FollowedTopicsStore(inMemoryStorage))
        val testUid = "harden1_batch3_empty_user"

        val repo = com.example.data.repository.MedicalUpdatesRepository(
            context = null,
            dao = fakeDao,
            preferences = prefs,
            fetcher = fetcher
        )

        // 1. Background worker path (`syncUserTopicsOnly`): when 0 topics are followed, 0 network requests are made
        httpCalls.set(0)
        val workerReport = repo.syncUserTopicsOnly(testUid)
        assertEquals("Background sync with no followed topics must fetch 0 items", 0, workerReport.insertedOrUpdatedCount)
        assertEquals("Background sync with no followed topics must make 0 HTTP calls", 0, httpCalls.get())

        // 2. Manual "Refresh Now" path (`syncAllSpecialties`): iterates all 58 specialties and isolates single-specialty failure
        val progressSteps = mutableListOf<Pair<Int, Int>>()
        val allReport = repo.syncAllSpecialties(
            uid = testUid,
            delayBetweenSpecialtiesMs = 0L,
            onProgress = { completed, total -> progressSteps.add(completed to total) }
        )
        assertEquals(58, com.example.data.repository.MedicalUpdatesRepository.all58SpecialtyTopics().size)
        assertEquals("Progress must start at 0/58", 0 to 58, progressSteps.first())
        assertEquals("Progress must reach 58/58 even when 1 specialty fails", 58 to 58, progressSteps.last())
        assertTrue("Remaining 57 specialties must still persist updates after 1 failure", allReport.insertedOrUpdatedCount >= 50)
    }

    @Test
    fun harden1_batch4_asthmaSearchReturnsAtLeast10RelevantResults() {
        val dataset = buildList {
            for (i in 1..12) {
                add(
                    com.example.domain.model.ResearchArticle(
                        articleKey = "asthma_$i",
                        title = "GINA Clinical Practice Guideline and Management of Severe Bronchial Asthma Study #$i",
                        authors = "Reddel HK, FitzGerald JM",
                        journal = "European Respiratory Journal",
                        publicationDate = "2025-0${(i % 9) + 1}-15",
                        abstractText = "Evidence-based clinical trial evaluating inhaled corticosteroids, biologics, and airway inflammation in acute and severe asthma exacerbations (Cohort #$i).",
                        doi = "10.1183/asthma.2025.$i",
                        pmid = "411001${i.toString().padStart(2, '0')}",
                        publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/411001${i.toString().padStart(2, '0')}/",
                        sourceDatabase = "PubMed",
                        keywords = listOf("Asthma", "Bronchial Hyperreactivity", "GINA")
                    )
                )
            }
            // Add unrelated articles that must obtain score == 0.0 and be filtered out
            for (j in 1..4) {
                add(
                    com.example.domain.model.ResearchArticle(
                        articleKey = "ortho_$j",
                        title = "Total Hip Arthroplasty Biomechanics #$j",
                        authors = "Ortho Team",
                        journal = "Bone Joint J",
                        publicationDate = "2026-03-01",
                        abstractText = "Orthopedic fixation and femoral stem stability.",
                        doi = "10.1302/ortho.2026.$j",
                        pmid = "4199000$j"
                    )
                )
            }
        }

        val ranked = com.example.data.remote.MultiDatabaseSearchService.rankAndFilterByBm25f(dataset, "asthma")
        assertTrue("Search for 'asthma' must return >= 10 relevant results (got ${ranked.size})", ranked.size >= 10)
        assertEquals(12, ranked.size)
        assertTrue(ranked.all { it.title.contains("Asthma", ignoreCase = true) })
    }

    @Test
    fun harden1_batch4_diabetesSearchReturnsAtLeast10RelevantResults() {
        val dataset = buildList {
            for (i in 1..12) {
                add(
                    com.example.domain.model.ResearchArticle(
                        articleKey = "diabetes_$i",
                        title = "ADA Standards of Care in Type 2 Diabetes Mellitus and Diabetic Ketoacidosis Trial #$i",
                        authors = "ElSayed NA, Gabbay RA",
                        journal = "Diabetes Care",
                        publicationDate = "2025-0${(i % 9) + 1}-10",
                        abstractText = "Glycemic control, SGLT2 inhibitors, GLP-1 receptor agonists, and insulin therapy in hospitalized patients with diabetes mellitus and DKA (#$i).",
                        doi = "10.2337/dc25-00$i",
                        pmid = "412002${i.toString().padStart(2, '0')}",
                        publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/412002${i.toString().padStart(2, '0')}/",
                        sourceDatabase = "PubMed",
                        keywords = listOf("Diabetes Mellitus", "Glycemic Control", "DKA")
                    )
                )
            }
            // Unrelated studies
            for (j in 1..3) {
                add(
                    com.example.domain.model.ResearchArticle(
                        articleKey = "derm_$j",
                        title = "Dermatologic Laser Resurfacing Protocol #$j",
                        authors = "Derm Group",
                        journal = "J Dermatol",
                        publicationDate = "2026-02-20",
                        abstractText = "Cosmetic epidermal laser ablation.",
                        doi = "10.1000/derm.$j",
                        pmid = "4188000$j"
                    )
                )
            }
        }

        val ranked = com.example.data.remote.MultiDatabaseSearchService.rankAndFilterByBm25f(dataset, "diabetes")
        assertTrue("Search for 'diabetes' must return >= 10 relevant results (got ${ranked.size})", ranked.size >= 10)
        assertEquals(12, ranked.size)
        assertTrue(ranked.all { it.title.contains("Diabetes", ignoreCase = true) })
    }

    @Test
    fun verify1b_initialForegroundSync_emptyRuns_recentSkips_offlineSkips_andRoomArticleIsCached() = kotlinx.coroutines.test.runTest {
        com.example.data.repository.MedicalUpdatesRepository.resetSessionForegroundSyncTrackerForTests()

        val inMemoryRows = mutableListOf<com.example.data.local.MedicalUpdateEntity>()
        val fakeDao = object : com.example.data.local.MedicalUpdateDao {
            override fun observeAll() = kotlinx.coroutines.flow.flowOf(inMemoryRows.toList())
            override fun observeGuidelines() = kotlinx.coroutines.flow.flowOf(inMemoryRows.filter { it.isGuideline })
            override fun observeEvidence() = kotlinx.coroutines.flow.flowOf(inMemoryRows.filter { !it.isGuideline })
            override suspend fun getAllSnapshot(): List<com.example.data.local.MedicalUpdateEntity> = inMemoryRows.toList()
            override suspend fun getAllIds(): List<String> = inMemoryRows.map { it.id }
            override suspend fun countAll(): Int = inMemoryRows.size
            override suspend fun upsertAll(items: List<com.example.data.local.MedicalUpdateEntity>) {
                items.forEach { entity ->
                    inMemoryRows.removeAll { it.id == entity.id }
                    inMemoryRows.add(entity)
                }
            }
            override suspend fun markOpened(id: String) {}
            override suspend fun pruneNonGuidelinesBeyondCap(maxTotalRows: Int): Int = 0
        }

        val httpCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val noOpLimiter = com.example.data.remote.HostRateLimiter(nowMillis = { 0L }, sleepMillis = {})
        val okHttp = okhttp3.OkHttpClient.Builder()
            .addInterceptor(okhttp3.Interceptor { chain ->
                val count = httpCalls.incrementAndGet()
                val req = chain.request()
                val body = """{"resultList":{"result":[{"title":"AutoSync Study #$count","authorString":"Al-Anhar Team","journalTitle":"ICM","firstPublicationDate":"2026-03-01","doi":"10.1000/autosync.$count","pmid":"7700$count","pubTypeList":{"pubType":["Practice Guideline"]}}]}}"""
                okhttp3.Response.Builder()
                    .request(req)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(okhttp3.ResponseBody.Companion.run { body.toResponseBody(okhttp3.MediaType.Companion.run { "application/json".toMediaType() }) })
                    .build()
            })
            .build()

        val fetcher = com.example.data.remote.MedicalUpdatesFetcher(okHttp, noOpLimiter, nowMillis = { 1768470000000L })
        val inMemoryStorage = object : com.example.data.local.KeyValueStorage {
            private val strings = mutableMapOf<String, String>()
            private val longs = mutableMapOf<String, Long>()
            override fun getString(key: String): String? = strings[key]
            override fun putString(key: String, value: String) { strings[key] = value }
            override fun getLong(key: String, default: Long): Long = longs[key] ?: default
            override fun putLong(key: String, value: Long) { longs[key] = value }
        }
        val prefs = com.example.data.local.MedicalUpdatesPreferences(com.example.data.local.FollowedTopicsStore(inMemoryStorage))
        val repo = com.example.data.repository.MedicalUpdatesRepository(
            context = null,
            dao = fakeDao,
            preferences = prefs,
            fetcher = fetcher
        )
        val nowMillis = 2_000_000_000_000L

        // 1. Offline -> does NOT run even when table is empty
        httpCalls.set(0)
        val offlineReport = repo.syncAllSpecialtiesIfNeededOnOpen(
            uid = "user_verify1b",
            isNetworkConnected = false,
            nowMillis = nowMillis,
            delayBetweenSpecialtiesMs = 0L
        )
        assertEquals(null, offlineReport)
        assertEquals("Offline must make 0 HTTP calls", 0, httpCalls.get())

        // 2. Empty table (or stale >24h) + online -> runs syncAllSpecialties automatically once
        inMemoryRows.clear()
        httpCalls.set(0)
        val emptyRunReport = repo.syncAllSpecialtiesIfNeededOnOpen(
            uid = "user_verify1b",
            isNetworkConnected = true,
            nowMillis = nowMillis,
            delayBetweenSpecialtiesMs = 0L
        )
        assertTrue("Empty table online must run initial auto-sync", emptyRunReport != null)
        assertTrue("Auto-sync must perform network requests across specialties", httpCalls.get() >= 58)

        // 3. Same session repeat -> does NOT run a second time in the same session
        val callsAfterFirstRun = httpCalls.get()
        val sameSessionRepeat = repo.syncAllSpecialtiesIfNeededOnOpen(
            uid = "user_verify1b",
            isNetworkConnected = true,
            nowMillis = nowMillis + 1_000L,
            delayBetweenSpecialtiesMs = 0L
        )
        assertEquals(null, sameSessionRepeat)
        assertEquals(callsAfterFirstRun, httpCalls.get())

        // 4. New session, non-empty table, recent sync (< 24h) -> does NOT run
        com.example.data.repository.MedicalUpdatesRepository.resetSessionForegroundSyncTrackerForTests()
        prefs.recordSyncMetadata("user_verify1b", nowMillis - (2L * 60L * 60L * 1000L), emptyList()) // 2 hours ago (< 24h)
        val recentReport = repo.syncAllSpecialtiesIfNeededOnOpen(
            uid = "user_verify1b",
            isNetworkConnected = true,
            nowMillis = nowMillis,
            delayBetweenSpecialtiesMs = 0L
        )
        assertEquals("Recent sync (<24h) with populated table must NOT re-run", null, recentReport)
        assertEquals(callsAfterFirstRun, httpCalls.get())

        // 5. Room CachedArticleEntity converted for UI/ViewModel must have isCached = true without touching JournalDatabase.kt
        val roomEntity = com.example.data.local.CachedArticleEntity(
            articleKey = "room_cached_1",
            title = "Cached Room Study on ARDS",
            authors = "Al-Anhar ICU",
            journal = "Intensive Care Med",
            publicationDate = "2026-02-15",
            abstractText = "Room cached abstract",
            doi = "10.1000/room.1",
            pmid = "41005555",
            pmcid = "",
            publicationType = "Practice Guideline",
            sourceDatabase = "PubMed",
            citationCount = 12,
            publisherUrl = "https://pubmed.ncbi.nlm.nih.gov/41005555/",
            openAccess = true,
            fullTextAvailable = true,
            pdfUrl = "",
            localPdfPath = "",
            preprint = false,
            retracted = false,
            retrievedAt = "2026-03-01 10:00",
            specialtyTrack = "CRITICAL_CARE",
            cachedAtMillis = 1768470000000L
        )
        val uiArticle = com.example.core.i18n.HardenCacheStrings.toCachedResearchArticle(roomEntity)
        assertTrue("Room cached article converted via ViewModel/UI helper must have isCached = true", uiArticle.isCached)
        assertEquals("2026-03-01 10:00", uiArticle.cachedAtLabel)
    }

    @Test
    fun part2And3_searchAcceleratorAndRespiratoryKnowledgeEngine_parses983CapsulesAndSupportsTypoTolerantSearch() = kotlinx.coroutines.test.runTest {
        // 1. Arabic diacritic stripping, alef/ta-marbuta normalization, and light stemming
        val normalizedAr = com.example.core.search.MedicalSearchAccelerator.normalizeClinicalText("الأَزْمَةُ التَّنَفُّسِيَّةُ وَالإِنْتَانُ وَآلَامُ الصَّدْرِ")
        assertTrue(normalizedAr.contains("الازمه"))
        assertTrue(normalizedAr.contains("انتان"))
        assertTrue(normalizedAr.contains("الام"))

        val stemmedAsthma = com.example.core.search.MedicalSearchAccelerator.lightStemArabicToken("الأزمة")
        assertEquals("ازمه", stemmedAsthma)

        // 2. Bounded Levenshtein distance (maxEdits = 2)
        val dist1 = com.example.core.search.MedicalSearchAccelerator.levenshteinDistance("ventilation", "ventilaton", maxEdits = 2)
        assertEquals(1, dist1)
        assertTrue(com.example.core.search.MedicalSearchAccelerator.isTypoTolerantMatch("ventilaton", "ventilation", maxEdits = 2))
        assertTrue(com.example.core.search.MedicalSearchAccelerator.isTypoTolerantMatch("drivng", "driving", maxEdits = 2))
        assertFalse(com.example.core.search.MedicalSearchAccelerator.isTypoTolerantMatch("cardiology", "ventilation", maxEdits = 2))

        // 3. In-memory Prefix Trie
        val trie = com.example.core.search.MedicalPrefixTrie()
        trie.insert("Mechanical Ventilation", "CAP-1")
        trie.insert("Driving Pressure", "CAP-2")
        trie.insert("التهوية الميكانيكية", "CAP-3")

        val prefixMatches = trie.searchPrefix("mech", limit = 5)
        assertTrue(prefixMatches.any { it.equals("Mechanical Ventilation", ignoreCase = true) })

        val typoPayloadIds = trie.searchPayloadIdsWithTypoTolerance("ventilaton", maxEdits = 2)
        assertTrue("CAP-1" in typoPayloadIds)

        // 4. RespiratoryKnowledgeRepository lazy parsing of 983 capsules on Dispatchers.IO
        val repo = com.example.data.repository.RespiratoryKnowledgeRepository(context = null)
        val allCapsules = repo.getAllCapsules()
        assertEquals("Must parse all 983 capsules from respiratory_master_database.json", 983, allCapsules.size)

        val drivingResults = repo.searchCapsules("driving pressure", limit = 20)
        assertTrue("Search for 'driving pressure' must return matching capsules", drivingResults.isNotEmpty())
        assertTrue(drivingResults.first().toResearchArticle().isCached)
        assertTrue(drivingResults.first().toGuidelineRecord().isCached)

        // Typo-tolerant search ("ventilaton" -> matches "ventilation")
        val typoResults = repo.searchCapsules("ventilaton", limit = 20)
        assertTrue("Typo-tolerant search for 'ventilaton' must return respiratory capsules", typoResults.isNotEmpty())

        // Arabic bilingual search ("تهوية ميكانيكية" / "ربو")
        val arabicResults = repo.searchCapsules("تهوية ميكانيكية", limit = 20)
        assertTrue("Arabic search for 'تهوية ميكانيكية' must return matching capsules", arabicResults.isNotEmpty())
    }
}

