package com.example

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.local.JournalDatabase
import com.example.data.local.MedicalUpdateEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JournalDatabaseMigrationTest {

    companion object {
        private const val TEST_DB_NAME = "migration_v2_to_v3_test.db"
    }

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java
    )

    @Test
    fun roomMigration_v2ToV3_preservesExistingData_andSupportsMedicalUpdatesAndPruning() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(TEST_DB_NAME)

        // 1. Create v2 SQLite DB from exported 2.json schema and insert existing data
        val v2Db = migrationHelper.createDatabase(TEST_DB_NAME, 2)
        v2Db.execSQL(
            """
            INSERT INTO cached_articles (
                articleKey, title, authors, journal, publicationDate, abstractText,
                doi, pmid, pmcid, publicationType, sourceDatabase, citationCount,
                publisherUrl, openAccess, fullTextAvailable, pdfUrl, localPdfPath,
                preprint, retracted, retrievedAt, specialtyTrack, cachedAtMillis
            ) VALUES (
                'doi:10.1000/v2-stay',
                'Existing V2 Article',
                'Al-Qahwi A',
                'Chest',
                '2025-05-01',
                'Preserved across v2->v3 migration.',
                '10.1000/v2-stay',
                '40999001',
                '',
                'Journal Article',
                'PubMed',
                10,
                'https://doi.org/10.1000/v2-stay',
                1,
                1,
                '',
                '',
                0,
                0,
                '2026-01-15T10:00:00Z',
                'RESPIRATORY_CARE',
                1768471200000
            )
            """.trimIndent()
        )
        v2Db.execSQL(
            """
            INSERT INTO exported_reports (reportTitle, languageCode, filePath, pageCount, createdAtMillis)
            VALUES ('V2 Clinical Report', 'en', '/tmp/v2.pdf', 3, 1768471300000)
            """.trimIndent()
        )
        v2Db.close()

        // 2. Run MIGRATION_2_3 and validate schema against exported 3.json asset
        val migratedDb = migrationHelper.runMigrationsAndValidate(
            TEST_DB_NAME,
            3,
            true,
            JournalDatabase.MIGRATION_2_3
        )
        migratedDb.close()

        // 3. Re-open through Room v3 and confirm preservation + pruning preserving guidelines
        val roomDb = Room.databaseBuilder(context, JournalDatabase::class.java, TEST_DB_NAME)
            .addMigrations(JournalDatabase.MIGRATION_1_2, JournalDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            val existingArticle = roomDb.cachedArticleDao().getByKey("doi:10.1000/v2-stay")
            assertEquals("Existing V2 Article", existingArticle?.title)

            val existingReports = roomDb.exportedReportDao().observeExportedReports().first()
            assertEquals(1, existingReports.size)
            assertEquals("V2 Clinical Report", existingReports.first().reportTitle)

            val updateDao = roomDb.medicalUpdateDao()
            val sampleUpdates = buildList {
                // Insert 2 guidelines with old timestamps + 5 non-guidelines
                add(
                    MedicalUpdateEntity(
                        id = "guide_1",
                        title = "Old Essential Guideline 1",
                        authors = "ESICM",
                        journalOrSource = "ICM",
                        publishedDate = "2024-01-01",
                        doi = "10.1000/g1",
                        pmid = "1",
                        url = "https://doi.org/10.1000/g1",
                        sourceId = "pubmed",
                        studyType = "GUIDELINE",
                        isGuideline = true,
                        isRetractionFlag = false,
                        topicKeys = "ARDS",
                        fetchedAtMillis = 100L,
                        isNew = true
                    )
                )
                add(
                    MedicalUpdateEntity(
                        id = "guide_2",
                        title = "Old Essential Guideline 2",
                        authors = "ATS",
                        journalOrSource = "AJRCCM",
                        publishedDate = "2024-02-01",
                        doi = "10.1000/g2",
                        pmid = "2",
                        url = "https://doi.org/10.1000/g2",
                        sourceId = "pubmed",
                        studyType = "GUIDELINE",
                        isGuideline = true,
                        isRetractionFlag = false,
                        topicKeys = "Sepsis",
                        fetchedAtMillis = 200L,
                        isNew = true
                    )
                )
                for (i in 1..5) {
                    add(
                        MedicalUpdateEntity(
                            id = "article_$i",
                            title = "Study $i",
                            authors = "Author $i",
                            journalOrSource = "Chest",
                            publishedDate = "2025-01-0$i",
                            doi = "10.1000/a$i",
                            pmid = "10$i",
                            url = "https://doi.org/10.1000/a$i",
                            sourceId = "pubmed",
                            studyType = "RCT",
                            isGuideline = false,
                            isRetractionFlag = false,
                            topicKeys = "ARDS",
                            fetchedAtMillis = 1000L + i,
                            isNew = true
                        )
                    )
                }
            }
            // Cap at 4 -> 2 guidelines kept + 2 newest non-guidelines (article_4, article_5)
            updateDao.upsertAndPrune(sampleUpdates, maxTotalRows = 4)
            assertEquals(4, updateDao.countAll())
            val remainingIds = updateDao.getAllIds().toSet()
            assertTrue("guide_1" in remainingIds)
            assertTrue("guide_2" in remainingIds)
            assertTrue("article_5" in remainingIds)
            assertTrue("article_4" in remainingIds)
        } finally {
            roomDb.close()
        }
    }
}
