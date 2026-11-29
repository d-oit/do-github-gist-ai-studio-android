package com.example.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.repository.syncWithGitHub
import java.util.concurrent.TimeUnit

/**
 * A WorkManager CoroutineWorker that synchronizes unsaved/unsynced local Gists to GitHub using the
 * [com.example.data.repository.GistRepository]. It requires a valid network connection.
 */
class GistSyncWorker(
  context: Context,
  workerParams: WorkerParameters,
  private val repository: com.example.data.repository.GistRepository
) : CoroutineWorker(context, workerParams) {

  override suspend fun doWork(): Result {
    if (repository.configPrefs.isOfflineOnly()) {
      Log.d(
        TAG,
        "Offline-Only mode active in preferences. Skipping background Gist synchronization."
      )
      return Result.success()
    }

    Log.d(TAG, "Starting background Gist synchronization (attempt #$runAttemptCount)...")

    return try {
      repository.updateSyncStatus(com.example.data.repository.SyncStatus.Syncing)
      val syncResult = repository.syncWithGitHub(trigger = "BACKGROUND")
      if (syncResult.isSuccess) {
        val successMsg = syncResult.getOrNull() ?: "Successfully synchronized"
        Log.d(TAG, "Gist synchronization succeeded: $successMsg")
        repository.updateSyncStatus(
          com.example.data.repository.SyncStatus.Success(successMsg, System.currentTimeMillis())
        )
        Result.success()
      } else {
        val throwable = syncResult.exceptionOrNull()
        val errorMsg = com.example.core.error.SyncErrorHandler.classifyError(throwable)
        Log.e(TAG, "Gist synchronization failed: $errorMsg (runAttemptCount: $runAttemptCount)")
        repository.updateSyncStatus(
          com.example.data.repository.SyncStatus.Error(errorMsg, System.currentTimeMillis())
        )

        // Do not retry unrecoverable auth/config errors or conflicts awaiting user input
        if (
          repository.activeConflict.value != null ||
            errorMsg.contains("conflict", ignoreCase = true) ||
            errorMsg.contains("token", ignoreCase = true) ||
            errorMsg.contains("auth", ignoreCase = true) ||
            errorMsg.contains("credential", ignoreCase = true) ||
            errorMsg.contains("config", ignoreCase = true)
        ) {
          Log.w(TAG, "Unrecoverable auth/config or conflict during sync. Terminating sync worker.")
          Result.failure()
        } else {
          Log.d(
            TAG,
            "Transient upload error. WorkManager will automatically retry on network restore."
          )
          Result.retry()
        }
      }
    } catch (e: Exception) {
      val classified = com.example.core.error.SyncErrorHandler.classifyError(e)
      Log.e(
        TAG,
        "Gist synchronization failed with exception (runAttemptCount: $runAttemptCount)",
        e
      )
      repository.updateSyncStatus(
        com.example.data.repository.SyncStatus.Error(classified, System.currentTimeMillis())
      )
      if (
        classified.contains("token", ignoreCase = true) ||
          classified.contains("auth", ignoreCase = true) ||
          classified.contains("credential", ignoreCase = true) ||
          classified.contains("config", ignoreCase = true)
      ) {
        Result.failure()
      } else {
        Result.retry()
      }
    }
  }

  companion object {
    private const val TAG = "GistSyncWorker"
    const val WORK_NAME = "gist_sync_work"
    const val PERIODIC_WORK_NAME = "gist_periodic_sync_work"
    private const val BACKOFF_DELAY_SECONDS = 10L

    /**
     * Builds standard network and device constraints for Gist upload synchronization. Enforces
     * CONNECTED network so work is queued while offline and automatically executed/retried when
     * network connection is restored.
     */
    fun createSyncConstraints(): Constraints {
      return Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    }

    /**
     * Enqueues a one-time synchronization work request. Requires an active network connection; if
     * offline or if upload fails, it automatically queues and retries when network connectivity is
     * restored.
     */
    fun enqueue(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
      try {
        val constraints = createSyncConstraints()
        val syncRequest =
          OneTimeWorkRequestBuilder<GistSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, syncRequest)
        Log.d(TAG, "GistSyncWorker enqueued unique work with policy: $policy")
      } catch (e: Exception) {
        Log.e(TAG, "WorkManager not available, skipping one-time sync enqueuing: ${e.message}")
      }
    }

    /**
     * Explicitly queues a retry for failed Gist uploads. Uses ExistingWorkPolicy.KEEP to preserve
     * any currently queued backoff schedule and retry when network is restored.
     */
    fun queueFailedUploadRetry(context: Context) {
      enqueue(context, ExistingWorkPolicy.KEEP)
    }

    /**
     * Enqueues a periodic background synchronization work request. Runs every 15 minutes to keep
     * the local database synchronized with the GitHub API when connected.
     */
    fun enqueuePeriodic(context: Context) {
      try {
        val constraints = createSyncConstraints()
        val periodicRequest =
          PeriodicWorkRequestBuilder<GistSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .addTag(TAG)
            .build()

        WorkManager.getInstance(context)
          .enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
          )
        Log.d(TAG, "GistSyncWorker enqueued unique periodic work")
      } catch (e: Exception) {
        Log.e(TAG, "WorkManager not available, skipping periodic sync enqueuing: ${e.message}")
      }
    }
  }
}
