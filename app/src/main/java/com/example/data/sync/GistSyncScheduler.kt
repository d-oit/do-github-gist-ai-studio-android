package com.example.data.sync

import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Reactively coordinates WorkManager scheduling for both:
 * 1. Immediate offline-mutation queue execution (`gist_sync_work`), enqueued whenever local Room
 *    Gists or Comments contain unsynchronized changes and Offline-Only mode is disabled.
 * 2. Periodic background synchronization (`gist_periodic_sync_work`), continuously kept in sync
 *    with user preferences (enabled flag, repeat interval, Wi-Fi-only constraint, and Offline-Only
 *    pause state).
 *
 * Instantiated via manual constructor injection in [com.example.DoGistHubApp] so UI screens and
 * ViewModels never schedule WorkManager jobs directly.
 */
class GistSyncScheduler(
  private val context: Context,
  private val repository: GistRepository,
  private val configPrefs: ConfigPrefs,
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

  private data class PendingQueueState(
    val hasPendingMutations: Boolean,
    val isOfflineOnly: Boolean,
    val requireUnmetered: Boolean,
  )

  private data class PeriodicScheduleConfig(
    val isOfflineOnly: Boolean,
    val isEnabled: Boolean,
    val intervalMinutes: Long,
    val requireUnmetered: Boolean,
  )

  private var observationJob: Job? = null

  /**
   * Starts observing Room unsynchronized change streams and reactive sync preferences on [scope].
   * Cancels any prior observation loop before starting a fresh one.
   */
  fun startObserving(scope: CoroutineScope) {
    observationJob?.cancel()
    observationJob =
      scope.launch(dispatcher) {
        launch { observeOfflineMutationQueue() }
        launch { observePeriodicSyncSchedule() }
      }
  }

  /** Stops all reactive observation coroutines. */
  fun stopObserving() {
    observationJob?.cancel()
    observationJob = null
  }

  /**
   * Ensures the periodic background sync schedule reflects the current persisted preferences
   * synchronously on startup.
   */
  fun reconcilePeriodicScheduleNow() {
    applyPeriodicSchedule(
      PeriodicScheduleConfig(
        isOfflineOnly = configPrefs.isOfflineOnly(),
        isEnabled = configPrefs.isPeriodicSyncEnabled(),
        intervalMinutes = configPrefs.getPeriodicSyncIntervalMinutes(),
        requireUnmetered = configPrefs.isWifiOnlySyncEnabled(),
      ),
    )
  }

  /**
   * Enqueues a one-time sync task when connectivity is restored or verified, respecting current
   * Offline-Only and Wi-Fi-only preferences.
   */
  fun enqueueOnConnectivityChange(
    policy: ExistingWorkPolicy,
    trigger: String = GistSyncWorker.TRIGGER_CONNECTIVITY,
  ) {
    if (configPrefs.isOfflineOnly()) {
      Log.d(TAG, "Offline-Only mode active; skipping connectivity sync enqueue.")
      return
    }
    GistSyncWorker.enqueue(
      context = context,
      policy = policy,
      trigger = trigger,
      requireUnmeteredNetwork = configPrefs.isWifiOnlySyncEnabled(),
    )
  }

  private suspend fun observeOfflineMutationQueue() {
    try {
      combine(
          repository.unsynchronizedGists,
          repository.unsynchronizedComments,
          configPrefs.offlineOnlyFlow,
          configPrefs.wifiOnlySyncFlow,
        ) { unsyncedGists, unsyncedComments, offlineOnly, wifiOnly ->
          PendingQueueState(
            hasPendingMutations = unsyncedGists.isNotEmpty() || unsyncedComments.isNotEmpty(),
            isOfflineOnly = offlineOnly,
            requireUnmetered = wifiOnly,
          )
        }
        .distinctUntilChanged()
        .collect { state ->
          if (state.isOfflineOnly) {
            GistSyncWorker.cancelPending(context)
          } else if (state.hasPendingMutations) {
            GistSyncWorker.enqueue(
              context = context,
              policy = ExistingWorkPolicy.KEEP,
              trigger = GistSyncWorker.TRIGGER_BACKGROUND,
              requireUnmeteredNetwork = state.requireUnmetered,
            )
          }
        }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Offline mutation queue observer failed: ${e.message}", e)
    }
  }

  private suspend fun observePeriodicSyncSchedule() {
    try {
      combine(
          configPrefs.offlineOnlyFlow,
          configPrefs.periodicSyncEnabledFlow,
          configPrefs.periodicSyncIntervalMinutesFlow,
          configPrefs.wifiOnlySyncFlow,
        ) { offlineOnly, enabled, intervalMinutes, wifiOnly ->
          PeriodicScheduleConfig(
            isOfflineOnly = offlineOnly,
            isEnabled = enabled,
            intervalMinutes = intervalMinutes,
            requireUnmetered = wifiOnly,
          )
        }
        .distinctUntilChanged()
        .collect { config -> applyPeriodicSchedule(config) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Periodic sync schedule observer failed: ${e.message}", e)
    }
  }

  private fun applyPeriodicSchedule(config: PeriodicScheduleConfig) {
    if (config.isOfflineOnly || !config.isEnabled) {
      GistSyncWorker.cancelPeriodic(context)
    } else {
      GistSyncWorker.enqueuePeriodic(
        context = context,
        intervalMinutes = config.intervalMinutes,
        requireUnmeteredNetwork = config.requireUnmetered,
        policy = ExistingPeriodicWorkPolicy.UPDATE,
      )
    }
  }

  companion object {
    private const val TAG = "GistSyncScheduler"
  }
}
