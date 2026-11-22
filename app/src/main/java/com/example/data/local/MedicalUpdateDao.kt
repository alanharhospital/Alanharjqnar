package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "medical_updates",
    indices = [
        Index(value = ["fetchedAtMillis"]),
        Index(value = ["isGuideline"]),
        Index(value = ["studyType"])
    ]
)
data class MedicalUpdateEntity(
    @PrimaryKey val id: String,
    val title: String,
    val authors: String,
    val journalOrSource: String,
    val publishedDate: String,
    val doi: String,
    val pmid: String,
    val url: String,
    val sourceId: String,
    val studyType: String,
    val isGuideline: Boolean,
    val isRetractionFlag: Boolean,
    val topicKeys: String,
    val fetchedAtMillis: Long,
    val isNew: Boolean
)

@Dao
interface MedicalUpdateDao {

    @Query("SELECT * FROM medical_updates ORDER BY publishedDate DESC, fetchedAtMillis DESC")
    fun observeAll(): Flow<List<MedicalUpdateEntity>>

    @Query("SELECT * FROM medical_updates WHERE isGuideline = 1 ORDER BY publishedDate DESC, fetchedAtMillis DESC")
    fun observeGuidelines(): Flow<List<MedicalUpdateEntity>>

    @Query(
        "SELECT * FROM medical_updates WHERE studyType IN ('RCT', 'EVIDENCE_SYNTHESIS') " +
            "ORDER BY publishedDate DESC, fetchedAtMillis DESC"
    )
    fun observeEvidence(): Flow<List<MedicalUpdateEntity>>

    @Query("SELECT id FROM medical_updates")
    suspend fun getAllIds(): List<String>

    @Query("SELECT * FROM medical_updates")
    suspend fun getAllSnapshot(): List<MedicalUpdateEntity>

    @Query("SELECT COUNT(*) FROM medical_updates")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MedicalUpdateEntity>)

    @Query("UPDATE medical_updates SET isNew = 0 WHERE id = :id")
    suspend fun markOpened(id: String)

    @Query(
        """
        DELETE FROM medical_updates
        WHERE isGuideline = 0
          AND id NOT IN (
            SELECT id FROM medical_updates
            ORDER BY isGuideline DESC, fetchedAtMillis DESC
            LIMIT :maxTotalRows
          )
        """
    )
    suspend fun pruneNonGuidelinesBeyondCap(maxTotalRows: Int = 1500): Int

    @Transaction
    suspend fun upsertAndPrune(items: List<MedicalUpdateEntity>, maxTotalRows: Int = 1500): Int {
        if (items.isNotEmpty()) {
            upsertAll(items)
        }
        return pruneNonGuidelinesBeyondCap(maxTotalRows)
    }
}
