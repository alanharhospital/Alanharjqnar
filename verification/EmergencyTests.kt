package gatestub


object JUnitAssert {
    fun assertEquals(m: String?, e: Any?, a: Any?) { if (e != a) throw AssertionError("${m ?: ""} expected=<$e> actual=<$a>") }
    fun assertEquals(e: Any?, a: Any?) = assertEquals(null, e, a)
    fun assertTrue(m: String?, c: Boolean) { if (!c) throw AssertionError(m) }
    fun assertTrue(c: Boolean) = assertTrue(null, c)
    fun assertFalse(m: String?, c: Boolean) { if (c) throw AssertionError(m) }
    fun assertFalse(c: Boolean) = assertFalse(null, c)
}

@Target(AnnotationTarget.FUNCTION) annotation class Test

object EmergencyGateRunner {
    fun run() {
        val fns = listOf<Pair<String, () -> Unit>>(
            "malariaNoLeak" to ::t1, "unknownNotice" to ::t2, "hepaticBlock" to ::t3,
            "typoSearch" to ::t4, "vaultSelfContained" to ::t5, "offlineDeck" to ::t6,
            "noticeStrings" to ::t7
        )
        var fail = 0
        fns.forEach { (n, f) ->
            try { f(); println("PASS  $n") } catch (e: Throwable) { fail++; println("FAIL  $n -> ${e.message}") }
        }
        if (fail != 0) kotlin.system.exitProcess(1) else println("ALL NEW UNIT TESTS PASSED (${fns.size})")
    }
        fun t1() {
        val malaria = com.example.core.clinical.ClinicalProtocolResolver.resolve(
            topic = "Malaria",
            narrativeHints = "fever, rigors, thrombocytopenia, recent travel to sub-Saharan Africa",
            candidateGuidelines = emptyList(),
            isArabic = false
        )
        JUnitAssert.assertEquals(
            "An explicit Malaria topic must resolve to the infectious family",
            com.example.core.clinical.ClinicalTopicFamily.INFECTIOUS,
            malaria.profile.family
        )
        JUnitAssert.assertTrue("Malaria must map to an exact protocol deck", malaria.hasExactProtocol)
        JUnitAssert.assertTrue(malaria.notice.isBlank())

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

        JUnitAssert.assertFalse("Malaria report leaked cirrhosis content", reportBlob.contains("cirrhos"))
        JUnitAssert.assertFalse(
            "Malaria report leaked SBP / spontaneous bacterial peritonitis",
            reportBlob.contains("spontaneous bacterial peritonitis") || reportBlob.contains("sbp")
        )
        JUnitAssert.assertFalse("Malaria report leaked paracentesis", reportBlob.contains("paracentesis"))
        JUnitAssert.assertFalse("Malaria report leaked variceal bleeding", reportBlob.contains("variceal"))
        JUnitAssert.assertTrue("Malaria deck must contain artesunate dosing", reportBlob.contains("artesunate"))
        JUnitAssert.assertTrue("Malaria deck must cite Harrison's chapter 225", reportBlob.contains("225"))
    }

        fun t2() {
        val unknown = com.example.core.clinical.ClinicalProtocolResolver.resolve(
            topic = "Zzz Qwerty Unmapped Syndrome",
            narrativeHints = "unspecified findings",
            candidateGuidelines = emptyList()
        )
        JUnitAssert.assertFalse(unknown.profile.isResolved)
        JUnitAssert.assertTrue("Unknown topic must map to no guideline deck", unknown.filteredGuidelines.isEmpty())
        JUnitAssert.assertTrue("Unknown topic must map to no differential deck", unknown.differentials.isEmpty())
        JUnitAssert.assertEquals(
            "No exact protocol mapped - refer to general supportive protocol",
            unknown.notice
        )
        JUnitAssert.assertEquals(
            "No exact protocol mapped - refer to general supportive protocol",
            com.example.core.clinical.ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic = false)
        )
        JUnitAssert.assertTrue(
            com.example.core.clinical.ClinicalTopicScopeGuard.noExactProtocolNotice(isArabic = true)
                .contains("لا يوجد بروتوكول مطابق")
        )
    }

        fun t3() {
        val malariaProfile = com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic("Malaria")
        val hepaticText = "Cirrhosis with SBP: diagnostic paracentesis, albumin 1.5 g/kg, terlipressin"
        JUnitAssert.assertFalse(
            "Hepatic protocol text must be rejected for a malaria topic",
            com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(malariaProfile, hepaticText)
        )
        val cirrhosisProfile = com.example.core.clinical.ClinicalTopicScopeGuard.resolveTopic("Cirrhosis with ascites")
        JUnitAssert.assertTrue(
            "Hepatic protocol text is valid for a hepatic topic",
            com.example.core.clinical.ClinicalTopicScopeGuard.isTextAllowedForTopic(cirrhosisProfile, hepaticText)
        )
        JUnitAssert.assertTrue(
            com.example.core.clinical.ClinicalTopicScopeGuard.textMentionsHepaticSyndrome(hepaticText)
        )
        JUnitAssert.assertTrue(
            com.example.core.clinical.ClinicalProtocolResolver
                .containsCrossFamilyLeak("Malaria", hepaticText)
        )
        JUnitAssert.assertFalse(
            com.example.core.clinical.ClinicalProtocolResolver
                .containsCrossFamilyLeak("Cirrhosis", hepaticText)
        )
    }

        fun t4() {
        val resolved = com.example.core.search.ClinicalSearchResilience.resolve("maycardi infraction")
        JUnitAssert.assertEquals(
            com.example.core.search.ClinicalSearchTier.TYPO_TOLERANT,
            resolved.tier
        )
        JUnitAssert.assertEquals("myocardial infarction", resolved.canonical)
        JUnitAssert.assertEquals("myocardial", resolved.corrections["maycardi"])
        JUnitAssert.assertEquals("infarction", resolved.corrections["infraction"])
        JUnitAssert.assertEquals("myocardial_infarction", resolved.concept?.id)
        JUnitAssert.assertTrue(
            "Search forms must include the STEMI/NSTEMI synonym family",
            resolved.searchForms.any { it.contains("stemi", ignoreCase = true) } ||
                resolved.concept!!.searchForms.any { it.contains("stemi", ignoreCase = true) }
        )

        // Tier 1 — an already-canonical query is still handled.
        val exact = com.example.core.search.ClinicalSearchResilience.resolve("Malaria")
        JUnitAssert.assertTrue(exact.canonical.lowercase().contains("malaria"))
        JUnitAssert.assertFalse(exact.wasCorrected)
    }

        fun t5() {
        JUnitAssert.assertTrue(
            "The offline vault must cover the emergency deck set",
            com.example.domain.clinical.LocalClinicalVault.allEntries.size >= 15
        )
        com.example.domain.clinical.LocalClinicalVault.allEntries.forEach { entry ->
            JUnitAssert.assertTrue("${entry.id} English protocol", entry.therapeuticProtocolEn.length > 80)
            JUnitAssert.assertTrue("${entry.id} Arabic protocol", entry.therapeuticProtocolAr.length > 40)
            JUnitAssert.assertTrue("${entry.id} investigations", entry.investigationsEn.isNotEmpty() && entry.investigationsAr.isNotEmpty())
            JUnitAssert.assertTrue("${entry.id} differentials", entry.differentialsEn.isNotEmpty() && entry.differentialsAr.isNotEmpty())
            JUnitAssert.assertEquals(
                "${entry.id} differential parity",
                entry.differentialsEn.size,
                entry.differentialsAr.size
            )
        }
    }

        fun t6() {
        listOf("Malaria", "maycardi infraction", "Pneumonia", "Sepsis", "Stroke", "Diabetic Ketoacidosis")
            .forEach { topic ->
                val articles = com.example.domain.clinical.LocalClinicalVault
                    .asResearchArticlesForTopic(topic, limit = 3)
                JUnitAssert.assertTrue("Offline fallback must not be empty for '$topic'", articles.isNotEmpty())
                JUnitAssert.assertTrue(
                    "Offline fallback articles must be fully rendered for '$topic'",
                    articles.all { it.title.isNotBlank() && it.abstractText.isNotBlank() && it.isCached }
                )
            }

        // Unknown topic: offline fallback returns nothing (the UI then renders the explicit notice)
        // instead of borrowing another disease's deck.
        JUnitAssert.assertTrue(
            com.example.domain.clinical.LocalClinicalVault
                .asResearchArticlesForTopic("Zzz Qwerty Unmapped Syndrome", limit = 3)
                .isEmpty()
        )
    }

        fun t7() {
        JUnitAssert.assertEquals(
            "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)",
            com.example.core.clinical.ClinicalTopicScopeGuard.Notice.OFFLINE_LOCAL_SOURCE_AR
        )
        JUnitAssert.assertEquals(
            "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)",
            com.example.ui.guidelines.guidelinesCopy(true).offlineBanner
        )
        JUnitAssert.assertEquals(
            "No exact protocol mapped - refer to general supportive protocol",
            com.example.ui.guidelines.guidelinesCopy(false).noExactProtocolNotice
        )
        JUnitAssert.assertEquals(
            "عرض المحتوى المحلي المعتمد أوفلاين (المزامنة مع الإنترنت غير متاحة حالياً)",
            com.example.core.clinical.ClinicalTopicScopeGuard.offlineLocalContentNotice(true)
        )
    }
}

fun main() = EmergencyGateRunner.run()
