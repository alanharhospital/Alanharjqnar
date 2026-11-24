package com.example

import com.example.domain.registry.AccessCode
import com.example.domain.registry.SearchMatchRank
import com.example.domain.registry.SourceRegistryLoader
import com.example.domain.registry.SourceRegistryRecord
import com.example.domain.registry.SourceRegistrySearch
import com.example.domain.registry.SourceUsePolicy
import com.example.domain.registry.SourceVerificationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SourceRegistryTest {

    private fun readRealAssetJson(): String {
        val candidates = listOf(
            File("src/main/assets/source_registry.json"),
            File("app/src/main/assets/source_registry.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate source_registry.json from ${File(".").absolutePath}")
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun realAsset_loadsSuccessfully_withAllInvariantsVerified() {
        val rawJson = readRealAssetJson()
        val result = SourceRegistryLoader.parseJson(rawJson)

        assertTrue("Expected zero loader rejections, got ${result.rejections}", result.rejections.isEmpty())
        assertTrue(result.records.isNotEmpty())
        assertEquals(result.records.size, result.counts.total)

        // Ensure no count/recommendation/version-claim keys exist in raw JSON
        assertFalse(rawJson.contains("\"recommendation_count\""))
        assertFalse(rawJson.contains("\"current_version\""))
        assertFalse(rawJson.contains("\"total_count\""))

        // Every record is UNVERIFIED with null last_verified and LINK_ONLY policy
        assertTrue(result.records.all { it.verificationStatus == SourceVerificationStatus.UNVERIFIED })
        assertTrue(result.records.all { it.lastVerified == null })
        assertTrue(result.records.all { it.usePolicy == SourceUsePolicy.LINK_ONLY })

        // Reported candidates exactly match ANH-0022, ANH-0032, ANH-0034
        val flaggedReported = result.records.filter { it.reportedCandidate }.map { it.id }.sorted()
        assertEquals(listOf("ANH-0022", "ANH-0032", "ANH-0034"), flaggedReported)
        assertEquals(3, result.counts.reportedCandidates)

        // no_content_use ids strictly flagged
        val expectedNoContentUse = listOf(
            "ANH-0049", "ANH-0095", "ANH-0096", "ANH-0097", "ANH-0098",
            "ANH-0121", "ANH-0167", "ANH-0193", "ANH-0194", "ANH-0195",
            "ANH-0196", "ANH-0197", "ANH-0198", "ANH-0199"
        )
        val actualNoContentUse = result.records.filter { it.noContentUse }.map { it.id }.sorted()
        assertEquals(expectedNoContentUse, actualNoContentUse)
        assertEquals(expectedNoContentUse.size, result.counts.noContentUse)

        // ANH-0200 DrugBank policy & note
        val drugBank = result.records.first { it.id == "ANH-0200" }
        assertEquals("DrugBank", drugBank.nameEn)
        assertEquals(SourceUsePolicy.LINK_ONLY, drugBank.usePolicy)
        assertEquals("license not checked", drugBank.notes)

        // Every non-null URL must be https and free of tracking params
        result.records.forEach { rec ->
            if (rec.url == null) {
                assertTrue("Null url must set needs_url_check=true for ${rec.id}", rec.needsUrlCheck)
            } else {
                assertTrue("Expected https url for ${rec.id}", rec.url.startsWith("https://"))
                assertFalse("Unexpected utm_ param on ${rec.id}", rec.url.contains("utm_", ignoreCase = true))
                assertFalse("Unexpected trk param on ${rec.id}", rec.url.contains("trk=", ignoreCase = true))
            }
        }
    }

    @Test
    fun loader_rejectsDuplicateIds_withoutCrashing() {
        val fixture = """
            [
              {
                "id": "ANH-0001",
                "name_en": "WHO",
                "url": "https://www.who.int/publications/who-guidelines",
                "access_codes": ["FT"],
                "verification_status": "UNVERIFIED",
                "use_policy": "LINK_ONLY",
                "needs_url_check": false
              },
              {
                "id": "ANH-0001",
                "name_en": "WHO Duplicate",
                "url": "https://www.who.int/",
                "access_codes": ["OA"],
                "verification_status": "UNVERIFIED",
                "use_policy": "LINK_ONLY",
                "needs_url_check": false
              }
            ]
        """.trimIndent()

        val result = SourceRegistryLoader.parseJson(fixture)
        assertEquals(1, result.records.size)
        assertEquals("WHO", result.records.first().nameEn)
        assertEquals(1, result.rejections.size)
        assertEquals("ANH-0001", result.rejections.first().id)
        assertTrue(result.rejections.first().reason.contains("Duplicate", ignoreCase = true))
    }

    @Test
    fun loader_rejectsNonHttpsUrls_andNullUrlWithoutCheckFlag() {
        val fixture = """
            [
              {
                "id": "ANH-9001",
                "name_en": "HTTP Source",
                "url": "http://example.org/guidelines",
                "verification_status": "UNVERIFIED",
                "use_policy": "LINK_ONLY",
                "needs_url_check": false
              },
              {
                "id": "ANH-9002",
                "name_en": "Null No Flag",
                "url": null,
                "verification_status": "UNVERIFIED",
                "use_policy": "LINK_ONLY",
                "needs_url_check": false
              },
              {
                "id": "ANH-9003",
                "name_en": "Null Allowed With Flag",
                "url": null,
                "verification_status": "UNVERIFIED",
                "use_policy": "LINK_ONLY",
                "needs_url_check": true,
                "notes": "partial: example.org/..."
              }
            ]
        """.trimIndent()

        val result = SourceRegistryLoader.parseJson(fixture)
        assertEquals(1, result.records.size)
        assertEquals("ANH-9003", result.records.first().id)
        assertNull(result.records.first().url)
        assertEquals(1, result.counts.nullUrls)
        assertEquals(2, result.rejections.size)
        assertEquals(listOf("ANH-9001", "ANH-9002"), result.rejections.map { it.id })
    }

    @Test
    fun loader_stripsTrackingParameters_andPreservesNonTrackingParams() {
        val fixture = """
            [
              {
                "id": "ANH-9010",
                "name_en": "Tracking Test",
                "url": "https://example.org/guide?topic=sepsis&utm_source=pdf&trk=abc&trk_campaign=x&fbclid=123",
                "access_codes": ["OA", "FT"],
                "verification_status": "UNVERIFIED",
                "use_policy": "LINK_ONLY",
                "needs_url_check": false
              },
              {
                "id": "ANH-9011",
                "name_en": "Tracking Only Test",
                "url": "https://example.org/only-tracking?utm_medium=social&trk=xyz",
                "verification_status": "UNVERIFIED",
                "use_policy": "LINK_ONLY",
                "needs_url_check": false
              }
            ]
        """.trimIndent()

        val result = SourceRegistryLoader.parseJson(fixture)
        assertTrue(result.rejections.isEmpty())
        assertEquals(2, result.records.size)
        assertEquals("https://example.org/guide?topic=sepsis", result.records[0].url)
        assertEquals("https://example.org/only-tracking", result.records[1].url)
    }

    @Test
    fun search_matchesIdAcronymEnglishArabicHostSpecialtyAndRanksCorrectly() {
        val realResult = SourceRegistryLoader.parseJson(readRealAssetJson())

        // Exact ID match on real asset
        val byId = SourceRegistrySearch.searchRanked(realResult.records, "ANH-0020")
        assertEquals("ANH-0020", byId.first().record.id)
        assertEquals(SearchMatchRank.EXACT_ID_OR_NAME_TOKEN, byId.first().rank)

        // Acronym search (SCCM) on real asset
        val byAcronym = SourceRegistrySearch.searchRanked(realResult.records, "sccm")
        assertTrue(byAcronym.any { it.record.id == "ANH-0020" && it.rank == SearchMatchRank.EXACT_ID_OR_NAME_TOKEN })
        // Host-only match on ANH-0021 (www.sccm.org, name is Surviving Sepsis Campaign) ranks as CONTAINS
        assertTrue(byAcronym.any { it.record.id == "ANH-0021" && it.rank == SearchMatchRank.CONTAINS })
        assertEquals("ANH-0020", byAcronym.first().record.id)

        // English name fragment match on real asset
        val byEnglishFragment = SourceRegistrySearch.search(realResult.records, "Surviving Sepsis")
        assertTrue(byEnglishFragment.any { it.id == "ANH-0021" })

        // Specialty & source_type matching
        assertTrue(SourceRegistrySearch.search(realResult.records, "COPD").any { it.id == "ANH-0033" })
        assertTrue(SourceRegistrySearch.search(realResult.records, "FOAMed").any { it.id == "ANH-0174" })

        // Conditional Arabic search test (asset has null name_ar due to PDF CMap corruption; verify normalizer + search on synthetic Arabic record + real asset condition)
        val hasArabicInAsset = realResult.records.any { !it.nameAr.isNullOrBlank() }
        if (hasArabicInAsset) {
            val sampleAr = realResult.records.first { !it.nameAr.isNullOrBlank() }.nameAr!!
            assertTrue(SourceRegistrySearch.search(realResult.records, sampleAr).isNotEmpty())
        }
        val arabicFixture = listOf(
            SourceRegistryRecord(
                id = "ANH-AR-1",
                nameEn = "Arabic Test",
                nameAr = "الجمعية السعودية للرعاية الحرجة",
                url = "https://example.org/"
            ),
            SourceRegistryRecord(
                id = "ANH-AR-2",
                nameEn = "Secondary Prefix",
                nameAr = "مرجع الإرشادات السريرية",
                url = "https://example.org/2"
            )
        )
        val arMatches = SourceRegistrySearch.searchRanked(arabicFixture, "الجمعيه")
        assertEquals(1, arMatches.size)
        assertEquals("ANH-AR-1", arMatches.first().record.id)
        assertEquals(SearchMatchRank.EXACT_ID_OR_NAME_TOKEN, arMatches.first().rank)
    }

    @Test
    fun counts_areComputedDynamicallyFromDataOnly() {
        val records = listOf(
            SourceRegistryRecord(
                id = "ANH-T1",
                nameEn = "One",
                url = "https://one.example/",
                accessCodes = listOf(AccessCode.OA, AccessCode.FT),
                reportedCandidate = true,
                usePolicy = SourceUsePolicy.LINK_ONLY
            ),
            SourceRegistryRecord(
                id = "ANH-T2",
                nameEn = "Two",
                url = null,
                needsUrlCheck = true,
                accessCodes = emptyList(),
                noContentUse = true,
                usePolicy = SourceUsePolicy.LINK_ONLY
            )
        )

        val counts = SourceRegistryLoader.computeCounts(records)
        assertEquals(2, counts.total)
        assertEquals(1, counts.byAccessCode[AccessCode.OA])
        assertEquals(1, counts.byAccessCode[AccessCode.FT])
        assertEquals(0, counts.byAccessCode[AccessCode.SUB])
        assertEquals(1, counts.unknownAccessCount)
        assertEquals(2, counts.byUsePolicy[SourceUsePolicy.LINK_ONLY])
        assertEquals(1, counts.reportedCandidates)
        assertEquals(1, counts.nullUrls)
        assertEquals(1, counts.noContentUse)
    }
}
