package com.example.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.repository.MedicalUpdatesRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

private const val TAG = "MedicalUpdatesWorker"

/**
 * Periodic background worker for Medical Updates (UPD-1).
 * Fetches updates for the user's followed topics into Room only.
 * Strictly posts NO Android system notifications and NO Firestore notifications.
 */
class MedicalUpdatesWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = Firebase.auth.currentUser?.uid ?: return Result.success()
        return try {
            val repository = MedicalUpdatesRepository(applicationContext)
            repository.syncFollowedTopics(uid)
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Medical updates background sync failed: ${e.message}")
            Result.retry()
        }
    }
}
