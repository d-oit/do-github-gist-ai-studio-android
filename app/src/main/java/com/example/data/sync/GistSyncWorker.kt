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
import androidx.work.workDataOf
import com.example.core.error.SyncErrorHandler
import com.example.data.repository.GistRepository
import com.example.data.repository.SyncStatus
import com.example.data.repository.syncWithGitHub
import java.util.concurrent.TimeUnit

/**
 * A WorkManager [CoroutineWorker] that synchronizes local Room database mutations (offline drafts,
 * edits, star toggles, soft-deletes, and offline comments) with the GitHub Gist API and refreshes
 * remote updates.
 *
 * Enforces network connectivity constraints so updates made while offline are automatically queued
 * by WorkManager and executed (with exponential backoff retries on transient failures) as soon as
 * connectivity returns.
 */
class GistSyncWorker(
  context: Context,
  workerParams: WorkerParameters,
  private val repository: GistRepository,
) : CoroutineWorker(context, workerParams) {

  override suspend fun doWork(): Result {
    if (repository.configPrefs.isOfflineOnly()) {
      Log.d(
        TAG,
        "Offline-Only mode active in preferences. Skipping background Gist synchronization.",
      )
      return Result.success()
    }

    val trigger =
      inputData.getString(KEY_SYNC_TRIGGER)?.takeIf { it.isNotBlank() } ?: TRIGGER_BACKGROUND
    Log.d(
      TAG,
      "Starting background Gist synchronization (trigger=$trigger, attempt #$runAttemptCount)...",
    )

    return try {
      repository.updateSyncStatus(SyncStatus.Syncing)
      var lastSuccessMessage = "Successfully synchronized"
      var drainPass = 0

      while (drainPass < MAX_DRAIN_PASSES && !isStopped) {
        drainPass++
        val syncResult = repository.syncWithGitHub(trigger = trigger)
        if (syncResult.isSuccess) {
          lastSuccessMessage = syncResult.getOrNull() ?: lastSuccessMessage
          val hasRemainingMutations =
            !repository.configPrefs.isOfflineOnly() &&
              (repository.getUnsynchronizedGists().isNotEmpty() ||
                repository.getUnsynchronizedComments().isNotEmpty())
          if (!hasRemainingMutations) {
            break
          }
          Log.d(
            TAG,
            "Additional local Room mutations detected during sync pass #$drainPass; draining queue...",
          )
        } else {
          val throwable = syncResult.exceptionOrNull()
          val errorMsg = SyncErrorHandler.classifyError(throwable)
          Log.e(
            TAG,
            "Gist synchronization failed (trigger=$trigger, attempt #$runAttemptCount): $errorMsg",
          )
          repository.updateSyncStatus(SyncStatus.Error(errorMsg, System.currentTimeMillis()))
          return resolveFailureResult(errorMsg)
        }
      }

      Log.d(TAG, "Gist synchronization succeeded (trigger=$trigger): $lastSuccessMessage")
      repository.updateSyncStatus(
        SyncStatus.Success(lastSuccessMessage, System.currentTimeMillis()),
      )
      Result.success()
    } catch (e: Exception) {
      val classified = SyncErrorHandler.classifyError(e)
      Log.e(
        TAG,
        "Gist synchronization failed with exception (trigger=$trigger, attempt #$runAttemptCount)",
        e,
      )
      repository.updateSyncStatus(SyncStatus.Error(classified, System.currentTimeMillis()))
      resolveFailureResult(classified)
    }
  }

  private fun resolveFailureResult(errorMsg: String): Result {
    if (isUnrecoverableError(errorMsg)) {
      Log.w(TAG, "Unrecoverable auth/config or conflict during sync. Terminating sync worker.")
      return Result.failure()
    }
    if (runAttemptCount >= MAX_RETRY_ATTEMPTS) {
      Log.w(
        TAG,
        "Reached maximum retry attempts ($MAX_RETRY_ATTEMPTS). Deferring to next periodic/connectivity window.",
      )
      return Result.failure()
    }
    Log.d(TAG, "Transient upload error. WorkManager will automatically retry on network restore.")
    return Result.retry()
  }

  private fun isUnrecoverableError(errorMsg: String): Boolean {
    return repository.activeConflict.value != null ||
      errorMsg.contains("conflict", ignoreCase = true) ||
      errorMsg.contains("token", ignoreCase = true) ||
      errorMsg.contains("auth", ignoreCase = true) ||
      errorMsg.contains("credential", ignoreCase = true) ||
      errorMsg.contains("config", ignoreCase = true)
  }

  companion object {
    private const val TAG = "GistSyncWorker"
    const val WORK_NAME = "gist_sync_work"
    const val PERIODIC_WORK_NAME = "gist_periodic_sync_work"
    const val TAG_PERIODIC = "gist_sync_periodic"
    const val TAG_PENDING_QUEUE = "gist_sync_pending_queue"

    const val KEY_SYNC_TRIGGER = "sync_trigger"
    const val TRIGGER_BACKGROUND = "BACKGROUND"
    const val TRIGGER_PERIODIC = "PERIODIC"
    const val TRIGGER_CONNECTIVITY = "CONNECTIVITY_RESTORED"

    const val MIN_PERIODIC_INTERVAL_MINUTES = 15L
    const val DEFAULT_PERIODIC_INTERVAL_MINUTES = 15L
    const val DEFAULT_FLEX_INTERVAL_MINUTES = 5L
    const val MAX_RETRY_ATTEMPTS = 5
    private const val MAX_DRAIN_PASSES = 3
    private const val BACKOFF_DELAY_SECONDS = 10L

    val SUPPORTED_PERIODIC_INTERVALS_MINUTES: List<Long> = listOf(15L, 30L, 60L, 180L, 360L)

    /** Ensures the periodic interval meets WorkManager's 15-minute minimum requirement. */
    fun sanitizePeriodicIntervalMinutes(intervalMinutes: Long): Long {
      return intervalMinutes.coerceAtLeast(MIN_PERIODIC_INTERVAL_MINUTES)
    }

    /** Computes a valid WorkManager flex window for the requested periodic repeat interval. */
    fun computeFlexIntervalMinutes(intervalMinutes: Long): Long {
      val safeInterval = sanitizePeriodicIntervalMinutes(intervalMinutes)
      return minOf(DEFAULT_FLEX_INTERVAL_MINUTES, safeInterval)
    }

    /**
     * Builds standard network constraints for Gist synchronization. Enforces
     * [NetworkType.CONNECTED] (or [NetworkType.UNMETERED] when Wi-Fi-only sync is enabled) so
     * updates made while offline are queued and automatically executed when connectivity returns.
     */
    fun createSyncConstraints(requireUnmeteredNetwork: Boolean = false): Constraints {
      val networkType =
        if (requireUnmeteredNetwork) NetworkType.UNMETERED else NetworkType.CONNECTED
      return Constraints.Builder().setRequiredNetworkType(networkType).build()
    }

    /**
     * Enqueues a one-time synchronization work request. Requires an active network connection; if
     * offline or if upload fails, WorkManager queues and retries when network connectivity is
     * restored.
     */
    fun enqueue(
      context: Context,
      policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
      trigger: String = TRIGGER_BACKGROUND,
      requireUnmeteredNetwork: Boolean = false,
    ) {
      try {
        val constraints = createSyncConstraints(requireUnmeteredNetwork)
        val syncRequest =
          OneTimeWorkRequestBuilder<GistSyncWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(KEY_SYNC_TRIGGER to trigger))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(TAG_PENDING_QUEUE)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, syncRequest)
        Log.d(
          TAG,
          "GistSyncWorker enqueued unique work (policy=$policy, trigger=$trigger, wifiOnly=$requireUnmeteredNetwork)",
        )
      } catch (e: Exception) {
        Log.e(TAG, "WorkManager not available, skipping one-time sync enqueuing: ${e.message}")
      }
    }

    /**
     * Explicitly queues a retry for failed Gist uploads. Uses [ExistingWorkPolicy.KEEP] to preserve
     * any currently queued backoff schedule and retry when network is restored.
     */
    fun queueFailedUploadRetry(context: Context, requireUnmeteredNetwork: Boolean = false) {
      enqueue(
        context = context,
        policy = ExistingWorkPolicy.KEEP,
        trigger = TRIGGER_BACKGROUND,
        requireUnmeteredNetwork = requireUnmeteredNetwork,
      )
    }

    /**
     * Enqueues a periodic background synchronization work request to keep the local Room database
     * synchronized with the GitHub Gist API whenever network connectivity is available.
     */
    fun enqueuePeriodic(
      context: Context,
      intervalMinutes: Long = DEFAULT_PERIODIC_INTERVAL_MINUTES,
      requireUnmeteredNetwork: Boolean = false,
      policy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.UPDATE,
    ) {
      try {
        val safeInterval = sanitizePeriodicIntervalMinutes(intervalMinutes)
        val flexMinutes = computeFlexIntervalMinutes(safeInterval)
        val constraints = createSyncConstraints(requireUnmeteredNetwork)
        val periodicRequest =
          PeriodicWorkRequestBuilder<GistSyncWorker>(
              safeInterval,
              TimeUnit.MINUTES,
              flexMinutes,
              TimeUnit.MINUTES,
            )
            .setConstraints(constraints)
            .setInputData(workDataOf(KEY_SYNC_TRIGGER to TRIGGER_PERIODIC))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(TAG_PERIODIC)
            .build()

        WorkManager.getInstance(context)
          .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, policy, periodicRequest)
        Log.d(
          TAG,
          "GistSyncWorker enqueued unique periodic work (interval=${safeInterval}m, flex=${flexMinutes}m, wifiOnly=$requireUnmeteredNetwork)",
        )
      } catch (e: Exception) {
        Log.e(TAG, "WorkManager not available, skipping periodic sync enqueuing: ${e.message}")
      }
    }

    /** Cancels the scheduled periodic background synchronization task. */
    fun cancelPeriodic(context: Context) {
      try {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
        Log.d(TAG, "Cancelled periodic GistSyncWorker ($PERIODIC_WORK_NAME)")
      } catch (e: Exception) {
        Log.e(TAG, "WorkManager not available, skipping periodic sync cancellation: ${e.message}")
      }
    }

    /** Cancels any pending one-time queued synchronization task. */
    fun cancelPending(context: Context) {
      try {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        Log.d(TAG, "Cancelled pending one-time GistSyncWorker ($WORK_NAME)")
      } catch (e: Exception) {
        Log.e(TAG, "WorkManager not available, skipping pending sync cancellation: ${e.message}")
      }
    }
  }
}
