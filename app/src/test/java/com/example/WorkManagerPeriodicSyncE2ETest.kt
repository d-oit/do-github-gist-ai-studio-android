package com.example

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.core.config.AppConfiguration
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.data.repository.SyncStatus
import com.example.data.repository.postGistComment
import com.example.data.repository.syncWithGitHub
import com.example.data.sync.GistSyncScheduler
import com.example.data.sync.GistSyncWorker
import com.example.data.sync.GistSyncWorkerFactory
import com.example.ui.components.ConfigBackgroundSyncCard
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.setPeriodicSyncEnabled
import com.example.ui.viewmodel.setWifiOnlySync
import com.example.ui.viewmodel.toggleOfflineOnly
import com.example.ui.viewmodel.updatePeriodicSyncInterval
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tier 1 Robolectric E2E tests verifying WorkManager periodic synchronization and reactive offline
 * mutation queueing from Room DB through [GistSyncScheduler], [GistSyncWorker], [GistRepository],
 * and [ConfigBackgroundSyncCard].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkManagerPeriodicSyncE2ETest {

  private val testDispatcher = StandardTestDispatcher()

  @get:Rule val composeTestRule = createComposeRule(testDispatcher)
  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApiService: OfflineSimulatingGitHubApiService
  private lateinit var repository: GistRepository
  private lateinit var syncScheduler: GistSyncScheduler
  private lateinit var viewModel: GistViewModel
  private lateinit var workManager: WorkManager

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()
    (context.applicationContext as? DoGistHubApp)?.syncScheduler?.stopObserving()

    database =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

    configPrefs = ConfigPrefs(context)
    configPrefs.clear()
    configPrefs.setGithubToken("ghp_workmanager_periodic_e2e_token")
    configPrefs.setOwnerLogin("testUser")
    configPrefs.setOwnerAvatarUrl("https://github.com/testUser.png")
    configPrefs.setOwnerId(12345)

    fakeApiService = OfflineSimulatingGitHubApiService()

    repository =
      GistRepository(
        gistDao = database.gistDao(),
        apiService = fakeApiService,
        configPrefs = configPrefs,
        syncHistoryDao = database.syncHistoryDao(),
        gistCommentDao = database.gistCommentDao(),
      )

    val workConfig =
      Configuration.Builder()
        .setMinimumLoggingLevel(Log.DEBUG)
        .setExecutor(SynchronousExecutor())
        .setTaskExecutor(SynchronousExecutor())
        .setWorkerFactory(GistSyncWorkerFactory(repository))
        .build()
    WorkManagerTestInitHelper.initializeTestWorkManager(context, workConfig)
    workManager = WorkManager.getInstance(context)

    syncScheduler =
      GistSyncScheduler(
        context = context,
        repository = repository,
        configPrefs = configPrefs,
        dispatcher = testDispatcher,
      )

    viewModel =
      GistViewModel(
        repository = repository,
        configPrefs = configPrefs,
        appConfiguration =
          object : AppConfiguration {
            override fun geminiApiKeyOrNull(): String? = null
          },
      )
  }

  @After
  fun tearDown() {
    syncScheduler.stopObserving()
    workManager.cancelAllWork().result.get()
    database.close()
    configPrefs.clear()
    Dispatchers.resetMain()
  }

  @Test
  fun test_offlineMutationsQueued_andExecutedByPeriodicWorkManagerWhenConnectivityReturns() =
    runTest(testDispatcher) {
      val testDriver = WorkManagerTestInitHelper.getTestDriver(context)
      assertNotNull("WorkManager TestDriver must be initialized", testDriver)

      // Seed an existing synced gist + a gist to delete offline
      val existingSyncedId = "remote_synced_gist_1"
      val gistToDeleteId = "remote_delete_gist_2"
      seedSyncedGist(existingSyncedId, "Original Synced Gist", "Synced.kt", "val v = 1")
      seedSyncedGist(gistToDeleteId, "Gist To Delete", "Remove.kt", "val dead = true")

      // Start reactive WorkManager scheduler (simulating DoGistHubApp)
      syncScheduler.reconcilePeriodicScheduleNow()
      syncScheduler.startObserving(backgroundScope)
      advanceUntilIdle()

      // Verify periodic sync is scheduled with CONNECTED constraint
      val periodicBefore =
        workManager.getWorkInfosForUniqueWork(GistSyncWorker.PERIODIC_WORK_NAME).get()
      assertEquals(1, periodicBefore.size)
      val periodicWorkInfo = periodicBefore.first()
      assertEquals(WorkInfo.State.ENQUEUED, periodicWorkInfo.state)
      assertEquals(NetworkType.CONNECTED, periodicWorkInfo.constraints.requiredNetworkType)
      assertEquals(
        TimeUnit.MINUTES.toMillis(GistSyncWorker.DEFAULT_PERIODIC_INTERVAL_MINUTES),
        periodicWorkInfo.periodicityInfo?.repeatIntervalMillis,
      )

      // Go OFFLINE and perform multiple Room mutations
      fakeApiService.isOffline = true

      repository.createLocalDraft(
        description = "Offline Queued Draft",
        files = listOf("OfflineDraft.kt" to "fun queuedOffline() = 42"),
        isPublic = true,
        isPinned = true,
      )
      repository.updateGistLocal(
        id = existingSyncedId,
        description = "Updated While Offline",
        files = listOf("Synced.kt" to "val v = 2 // offline edit"),
        isPublic = true,
        isPinned = false,
      )
      repository.toggleStar(existingSyncedId)
      repository.deleteGist(gistToDeleteId)
      repository.postGistComment(existingSyncedId, "Offline queued comment")
      advanceUntilIdle()

      // Verify WorkManager reactively queued a pending sync job with CONNECTED constraint
      val pendingInfos = workManager.getWorkInfosForUniqueWork(GistSyncWorker.WORK_NAME).get()
      assertFalse("Pending one-time sync work must be enqueued", pendingInfos.isEmpty())
      assertEquals(NetworkType.CONNECTED, pendingInfos.first().constraints.requiredNetworkType)

      // Verify mutations remain queued if connectivity is still unavailable during a worker run
      testDriver!!.setAllConstraintsMet(pendingInfos.first().id)
      val afterOfflineAttempt =
        workManager.getWorkInfosForUniqueWork(GistSyncWorker.WORK_NAME).get().first()
      assertEquals(
        "Worker should schedule retry when network call fails",
        WorkInfo.State.ENQUEUED,
        afterOfflineAttempt.state,
      )
      assertEquals(3, database.gistDao().getUnsynchronizedGists().size)
      assertEquals(1, database.gistCommentDao().getUnsynchronizedComments().size)

      // RESTORE CONNECTIVITY and advance the periodic WorkManager sync interval
      fakeApiService.isOffline = false
      testDriver.setPeriodDelayMet(periodicWorkInfo.id)
      testDriver.setAllConstraintsMet(periodicWorkInfo.id)

      // Verify ALL queued offline Room mutations were executed against GitHub Gist API
      assertTrue(
        "All unsynchronized Gists must be cleared after periodic sync",
        database.gistDao().getUnsynchronizedGists().isEmpty(),
      )
      assertTrue(
        "All unsynchronized Comments must be cleared after periodic sync",
        database.gistCommentDao().getUnsynchronizedComments().isEmpty(),
      )
      assertTrue(
        "GitHub API must contain newly pushed offline draft",
        fakeApiService.gistsList.any { it.description == "Offline Queued Draft" },
      )
      val patchedRemote = fakeApiService.gistsList.find { it.id == existingSyncedId }
      assertNotNull("Patched remote gist must exist", patchedRemote)
      assertEquals("Updated While Offline", patchedRemote?.description)
      assertEquals(
        "val v = 2 // offline edit",
        patchedRemote?.files?.get("Synced.kt")?.content,
      )
      assertTrue(
        "Queued star mutation must be pushed to GitHub",
        fakeApiService.starredGistIds.contains(existingSyncedId),
      )
      assertFalse(
        "Queued deletion must remove gist from GitHub",
        fakeApiService.gistsList.any { it.id == gistToDeleteId },
      )
      assertTrue(
        "Queued comment must be posted to GitHub",
        fakeApiService.commentsMap[existingSyncedId].orEmpty().any {
          it.body == "Offline queued comment"
        },
      )

      // Verify sync status & PERIODIC history entry recorded
      assertTrue(repository.syncStatus.value is SyncStatus.Success)
      val history = database.syncHistoryDao().observeRecentSyncHistory().first()
      assertTrue(
        "Sync history should contain a PERIODIC SUCCESS entry",
        history.any { it.trigger == GistSyncWorker.TRIGGER_PERIODIC && it.status == "SUCCESS" },
      )
    }

  @Test
  fun test_offlineOnlyToggle_pausesAndReactivelyResumesQueuedWorkManagerSync() =
    runTest(testDispatcher) {
      val testDriver = WorkManagerTestInitHelper.getTestDriver(context)!!

      syncScheduler.reconcilePeriodicScheduleNow()
      syncScheduler.startObserving(backgroundScope)
      advanceUntilIdle()

      // Enable Offline-Only mode -> periodic work should be cancelled
      viewModel.toggleOfflineOnly()
      testDispatcher.scheduler.runCurrent()
      kotlinx.coroutines.yield()
      testDispatcher.scheduler.runCurrent()
      advanceUntilIdle()
      // Let the scheduler's IO collector process the preference emission before querying WorkManager.
      kotlinx.coroutines.withContext(testDispatcher) { kotlinx.coroutines.yield() }
      advanceUntilIdle()

      val periodicWhilePaused =
        workManager.getWorkInfosForUniqueWork(GistSyncWorker.PERIODIC_WORK_NAME).get()
      assertTrue(
        "Periodic work must be cancelled while Offline-Only mode is active",
        periodicWhilePaused.all { it.state == WorkInfo.State.CANCELLED },
      )

      // Create offline draft while Offline-Only mode is ON -> no pending sync work enqueued
      repository.createLocalDraft(
        description = "Draft Created In Offline-Only Mode",
        files = listOf("PausedDraft.kt" to "val offline = true"),
        isPublic = true,
        isPinned = false,
      )
      testDispatcher.scheduler.runCurrent()
      kotlinx.coroutines.yield()
      testDispatcher.scheduler.runCurrent()
      advanceUntilIdle()

      val pendingWhilePaused = workManager.getWorkInfosForUniqueWork(GistSyncWorker.WORK_NAME).get()
      assertTrue(
        "Pending work must not be active while Offline-Only mode is ON",
        pendingWhilePaused.all { it.state == WorkInfo.State.CANCELLED },
      )

      // Disable Offline-Only mode -> scheduler reactively re-enqueues pending & periodic work
      viewModel.toggleOfflineOnly()
      testDispatcher.scheduler.runCurrent()
      kotlinx.coroutines.yield()
      testDispatcher.scheduler.runCurrent()
      advanceUntilIdle()

      val pendingAfterResume = workManager.getWorkInfosForUniqueWork(GistSyncWorker.WORK_NAME).get()
      assertTrue(
        "Pending work must be reactively enqueued when Offline-Only mode turns OFF",
        pendingAfterResume.any { it.state == WorkInfo.State.ENQUEUED },
      )
      val periodicAfterResume =
        workManager.getWorkInfosForUniqueWork(GistSyncWorker.PERIODIC_WORK_NAME).get()
      assertTrue(
        "Periodic work must be reactively rescheduled when Offline-Only mode turns OFF",
        periodicAfterResume.any { it.state == WorkInfo.State.ENQUEUED },
      )

      // Execute the newly queued work and verify draft syncs to GitHub
      val enqueuedPending = pendingAfterResume.first { it.state == WorkInfo.State.ENQUEUED }
      testDriver.setAllConstraintsMet(enqueuedPending.id)

      assertTrue(database.gistDao().getUnsynchronizedGists().isEmpty())
      assertTrue(
        fakeApiService.gistsList.any { it.description == "Draft Created In Offline-Only Mode" },
      )
    }

  @Test
  fun test_backgroundSyncSettingsUi_updatesPeriodicScheduleAndConstraintsReactively() =
    runTest(testDispatcher) {
      syncScheduler.reconcilePeriodicScheduleNow()
      syncScheduler.startObserving(backgroundScope)
      advanceUntilIdle()

      composeTestRule.setContent {
        MyApplicationTheme {
          val enabled by viewModel.periodicSyncEnabled.collectAsStateWithLifecycle()
          val interval by viewModel.periodicSyncIntervalMinutes.collectAsStateWithLifecycle()
          val wifiOnly by viewModel.wifiOnlySync.collectAsStateWithLifecycle()
          val offlineOnly by viewModel.isOfflineOnly.collectAsStateWithLifecycle()

          ConfigBackgroundSyncCard(
            isPeriodicSyncEnabled = enabled,
            intervalMinutes = interval,
            isWifiOnly = wifiOnly,
            isOfflineOnly = offlineOnly,
            onPeriodicSyncEnabledChange = { viewModel.setPeriodicSyncEnabled(it) },
            onIntervalChange = { viewModel.updatePeriodicSyncInterval(it) },
            onWifiOnlyChange = { viewModel.setWifiOnlySync(it) },
          )
        }
      }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      // Select 30m interval and toggle Wi-Fi Only ON via Compose UI
      composeTestRule.onNodeWithTag("periodic_interval_chip_30").performClick()
      composeTestRule.onNodeWithTag("wifi_only_sync_switch").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()
      // Scheduler collection runs on its injected dispatcher; flush it before inspecting WorkManager.
      kotlinx.coroutines.withContext(testDispatcher) { kotlinx.coroutines.yield() }
      advanceUntilIdle()

      val updatedPeriodic =
        workManager.getWorkInfosForUniqueWork(GistSyncWorker.PERIODIC_WORK_NAME).get().first()
      assertEquals(WorkInfo.State.ENQUEUED, updatedPeriodic.state)
      assertEquals(
        "Expected UNMETERED (wifiOnlyFlow=${configPrefs.wifiOnlySyncFlow.value}, intervalFlow=${configPrefs.periodicSyncIntervalMinutesFlow.value}, actualIntervalMs=${updatedPeriodic.periodicityInfo?.repeatIntervalMillis})",
        NetworkType.UNMETERED,
        updatedPeriodic.constraints.requiredNetworkType,
      )
      assertEquals(
        TimeUnit.MINUTES.toMillis(30L),
        updatedPeriodic.periodicityInfo?.repeatIntervalMillis,
      )

      // Disable periodic sync via Compose switch -> WorkManager cancels periodic work
      composeTestRule.onNodeWithTag("periodic_sync_switch").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      val cancelledPeriodic =
        workManager.getWorkInfosForUniqueWork(GistSyncWorker.PERIODIC_WORK_NAME).get()
      assertTrue(cancelledPeriodic.all { it.state == WorkInfo.State.CANCELLED })
    }

  @Test
  fun test_concurrentSyncInvocations_serializedByMutex_neverDuplicateDraftUploads() =
    runTest(testDispatcher) {
      repository.createLocalDraft(
        description = "Single Upload Mutex Draft",
        files = listOf("Mutex.kt" to "val atomic = true"),
        isPublic = true,
        isPinned = false,
      )

      val firstSync = async { repository.syncWithGitHub(trigger = GistSyncWorker.TRIGGER_PERIODIC) }
      val secondSync = async { repository.syncWithGitHub(trigger = "MANUAL") }
      val results = awaitAll(firstSync, secondSync)

      assertTrue("Both serialized sync calls should succeed", results.all { it.isSuccess })
      val matchingRemote =
        fakeApiService.gistsList.filter { it.description == "Single Upload Mutex Draft" }
      assertEquals(
        "Mutex serialization must prevent duplicate GitHub Gist creation",
        1,
        matchingRemote.size,
      )
    }

  private suspend fun seedSyncedGist(
    id: String,
    description: String,
    filename: String,
    content: String,
  ) {
    val gist =
      GistEntity(
        id = id,
        description = description,
        htmlUrl = "https://gist.github.com/testUser/$id",
        url = "https://api.github.com/gists/$id",
        createdAt = "2026-07-09T09:00:00Z",
        updatedAt = "2026-07-09T09:00:00Z",
        nodeId = "node_$id",
        isPublic = true,
        isPinned = false,
        isLocalOnly = false,
        isDirty = false,
        isDeleted = false,
        ownerLogin = "testUser",
        ownerId = 12345,
        ownerAvatarUrl = "https://github.com/testUser.png",
        syncedFilenames = listOf(filename),
        lastSyncedUpdatedAt = "2026-07-09T09:00:00Z",
      )
    val file =
      GistFileEntity(
        fileId = "file_$id",
        gistId = id,
        filename = filename,
        type = "text/plain",
        language = "Kotlin",
        rawUrl = "https://gist.github.com/raw/$id/$filename",
        size = content.length.toLong(),
        content = content,
      )
    database.gistDao().upsertGistWithFiles(gist, listOf(file))
    fakeApiService.gistsList.add(
      com.example.data.remote.model.GistResponse(
        id = id,
        description = description,
        htmlUrl = gist.htmlUrl,
        url = gist.url,
        createdAt = gist.createdAt,
        updatedAt = gist.updatedAt,
        nodeId = gist.nodeId,
        isPublic = true,
        owner = fakeApiService.defaultOwner,
        files =
          mapOf(
            filename to
              com.example.data.remote.model.GistFileResponse(
                filename = filename,
                type = "text/plain",
                language = "Kotlin",
                rawUrl = file.rawUrl,
                size = file.size,
                content = content,
              ),
          ),
      ),
    )
  }
}
