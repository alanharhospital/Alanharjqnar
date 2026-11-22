package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.model.ResearchArticle
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "cached_articles",
    indices = [Index(value = ["cachedAtMillis"])]
)
data class CachedArticleEntity(
    @PrimaryKey val articleKey: String,
    val title: String,
    val authors: String,
    val journal: String,
    val publicationDate: String,
    val abstractText: String,
    val doi: String,
    val pmid: String,
    val pmcid: String,
    val publicationType: String,
    val sourceDatabase: String,
    val citationCount: Int,
    val publisherUrl: String,
    val openAccess: Boolean,
    val fullTextAvailable: Boolean,
    val pdfUrl: String,
    val localPdfPath: String,
    val preprint: Boolean,
    val retracted: Boolean,
    val retrievedAt: String,
    val specialtyTrack: String,
    val cachedAtMillis: Long
) {
    fun toResearchArticle(): ResearchArticle = ResearchArticle(
        articleKey = articleKey,
        title = title,
        authors = authors,
        journal = journal,
        publicationDate = publicationDate,
        abstractText = abstractText,
        doi = doi,
        pmid = pmid,
        pmcid = pmcid,
        publicationType = publicationType,
        sourceDatabase = sourceDatabase,
        contributingSources = listOf(sourceDatabase).filter { it.isNotBlank() },
        citationCount = citationCount,
        publisherUrl = publisherUrl,
        openAccess = openAccess,
        fullTextAvailable = fullTextAvailable,
        pdfUrl = pdfUrl,
        preprint = preprint,
        retracted = retracted,
        retrievedAt = retrievedAt,
        specialtyTrack = specialtyTrack
    )

    companion object {
        fun fromArticle(article: ResearchArticle, localPdfPath: String = ""): CachedArticleEntity =
            CachedArticleEntity(
                articleKey = article.articleKey,
                title = article.title,
                authors = article.authors,
                journal = article.journal,
                publicationDate = article.publicationDate,
                abstractText = article.abstractText,
                doi = article.doi,
                pmid = article.pmid,
                pmcid = article.pmcid,
                publicationType = article.publicationType,
                sourceDatabase = article.sourceDatabase,
                citationCount = article.citationCount,
                publisherUrl = article.publisherUrl,
                openAccess = article.openAccess,
                fullTextAvailable = article.fullTextAvailable,
                pdfUrl = article.pdfUrl,
                localPdfPath = localPdfPath,
                preprint = article.preprint,
                retracted = article.retracted,
                retrievedAt = article.retrievedAt,
                specialtyTrack = article.specialtyTrack,
                cachedAtMillis = System.currentTimeMillis()
            )
    }
}

@Entity(tableName = "sync_logs")
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sourceName: String,
    val status: String,
    val message: String,
    val discoveredCount: Int,
    val timestampMillis: Long
)

@Entity(
    tableName = "exported_reports",
    indices = [Index(value = ["createdAtMillis"])]
)
data class ExportedReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val reportTitle: String,
    val languageCode: String,
    val filePath: String,
    val pageCount: Int,
    val createdAtMillis: Long
)

@Dao
interface CachedArticleDao {
    @Query("SELECT * FROM cached_articles ORDER BY cachedAtMillis DESC LIMIT 100")
    fun observeCachedArticles(): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE localPdfPath != '' ORDER BY cachedAtMillis DESC")
    fun observeDownloadedPdfs(): Flow<List<CachedArticleEntity>>

    @Query("SELECT * FROM cached_articles WHERE articleKey = :key LIMIT 1")
    suspend fun getByKey(key: String): CachedArticleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedArticleEntity>)

    @Query("UPDATE cached_articles SET localPdfPath = :localPath WHERE articleKey = :key")
    suspend fun updateLocalPdfPath(key: String, localPath: String)
}

@Dao
interface SyncLogDao {
    @Query("SELECT * FROM sync_logs ORDER BY timestampMillis DESC LIMIT 50")
    fun observeSyncLogs(): Flow<List<SyncLogEntity>>

    @Insert
    suspend fun insertLog(log: SyncLogEntity)

    @Query("DELETE FROM sync_logs")
    suspend fun clearLogs()
}

@Dao
interface ExportedReportDao {
    @Query("SELECT * FROM exported_reports ORDER BY createdAtMillis DESC LIMIT 50")
    fun observeExportedReports(): Flow<List<ExportedReportEntity>>

    @Insert
    suspend fun insertReport(report: ExportedReportEntity): Long

    @Query("DELETE FROM exported_reports WHERE id = :id")
    suspend fun deleteReportById(id: Long)
}

@Database(
    entities = [
        CachedArticleEntity::class,
        SyncLogEntity::class,
        ExportedReportEntity::class,
        MedicalUpdateEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun cachedArticleDao(): CachedArticleDao
    abstract fun syncLogDao(): SyncLogDao
    abstract fun exportedReportDao(): ExportedReportDao
    abstract fun medicalUpdateDao(): MedicalUpdateDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_cached_articles_cachedAtMillis` ON `cached_articles` (`cachedAtMillis`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exported_reports` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `reportTitle` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_exported_reports_createdAtMillis` ON `exported_reports` (`createdAtMillis`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medical_updates` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `authors` TEXT NOT NULL,
                        `journalOrSource` TEXT NOT NULL,
                        `publishedDate` TEXT NOT NULL,
                        `doi` TEXT NOT NULL,
                        `pmid` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `studyType` TEXT NOT NULL,
                        `isGuideline` INTEGER NOT NULL,
                        `isRetractionFlag` INTEGER NOT NULL,
                        `topicKeys` TEXT NOT NULL,
                        `fetchedAtMillis` INTEGER NOT NULL,
                        `isNew` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_medical_updates_fetchedAtMillis` ON `medical_updates` (`fetchedAtMillis`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_medical_updates_isGuideline` ON `medical_updates` (`isGuideline`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_medical_updates_studyType` ON `medical_updates` (`studyType`)"
                )
            }
        }

        @Volatile
        private var INSTANCE: JournalDatabase? = null

        fun getInstance(context: Context): JournalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JournalDatabase::class.java,
                    "alanhar_journal_offline.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
