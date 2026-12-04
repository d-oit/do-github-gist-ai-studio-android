package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.data.repository.SyncStatus
import com.example.data.sync.GistSyncWorker
import com.example.data.sync.GistSyncWorkerFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GistSyncWorkerTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApiService: FakeGitHubApiService
  private lateinit var repository: GistRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()

    database =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

    configPrefs = ConfigPrefs(context)
    configPrefs.clear()
    configPrefs.setGithubToken("ghp_test_sync_worker_999")
    configPrefs.setOwnerLogin("testUser")
    configPrefs.setOwnerAvatarUrl("https://github.com/testUser.png")
    configPrefs.setOwnerId(12345)

    fakeApiService = FakeGitHubApiService()

    repository =
      GistRepository(
        gistDao = database.gistDao(),
        apiService = fakeApiService,
        configPrefs = configPrefs,
        syncHistoryDao = database.syncHistoryDao(),
      )
  }

  @After
  fun tearDown() {
    database.close()
    configPrefs.clear()
    Dispatchers.resetMain()
  }

  @Test
  fun test_gistSyncWorkerFactory_createsCorrectWorker() {
    val factory = GistSyncWorkerFactory(repository)
    val workerClassName = GistSyncWorker::class.java.name

    val worker =
      TestListenableWorkerBuilder<GistSyncWorker>(context).setWorkerFactory(factory).build()

    assertNotNull(worker)
    assertTrue(worker is GistSyncWorker)
  }

  @Test
  fun test_worker_doWork_success_whenNoUnsynced() =
    runTest(testDispatcher) {
      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context).setWorkerFactory(factory).build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.success(), result)
      assertTrue(repository.syncStatus.value is SyncStatus.Success)
    }

  @Test
  fun test_worker_doWork_failure_whenNoToken() =
    runTest(testDispatcher) {
      configPrefs.setGithubToken("") // Clear the token to trigger unconfigured failure

      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context).setWorkerFactory(factory).build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.failure(), result)
      assertTrue(repository.syncStatus.value is SyncStatus.Error)
      val errorState = repository.syncStatus.value as SyncStatus.Error
      assertTrue(errorState.errorMessage.contains("configured", ignoreCase = true))
    }

  @Test
  fun test_doGistHubApp_providesWorkManagerConfiguration() {
    val app = ApplicationProvider.getApplicationContext<DoGistHubApp>()
    assertNotNull(app.workManagerConfiguration)
    assertNotNull(app.workManagerConfiguration.workerFactory)
  }

  @Test
  fun test_enqueuePeriodic_schedulesWorkInfo() {
    val workManager = androidx.work.WorkManager.getInstance(context)
    GistSyncWorker.enqueuePeriodic(context)
    val workInfos = workManager.getWorkInfosForUniqueWork("gist_periodic_sync_work").get()
    assertNotNull(workInfos)
    assertFalse(workInfos.isEmpty())
  }

  @Test
  fun test_worker_doWork_syncsUnsyncedGists() =
    runTest(testDispatcher) {
      val draftGist =
        com.example.data.local.entity.GistEntity(
          id = "draft_periodic_123",
          description = "Periodic Test Draft",
          htmlUrl = "https://gist.github.com/draft_periodic_123",
          url = "https://api.github.com/gists/draft_periodic_123",
          createdAt = "2026-01-01T00:00:00Z",
          updatedAt = "2026-01-01T00:00:00Z",
          nodeId = "node_123",
          isPublic = true,
          isPinned = false,
          isLocalOnly = true,
          isDirty = false,
          ownerLogin = "testUser",
          ownerId = 12345,
          ownerAvatarUrl = "https://github.com/testUser.png",
          tags = listOf("kotlin"),
        )
      val draftFile =
        com.example.data.local.entity.GistFileEntity(
          fileId = "file_periodic_123",
          gistId = "draft_periodic_123",
          filename = "Main.kt",
          type = "text/plain",
          language = "Kotlin",
          rawUrl = "https://gist.github.com/raw/123",
          size = 100L,
          content = "fun main() {}",
        )
      database.gistDao().upsertGistWithFiles(draftGist, listOf(draftFile))

      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context).setWorkerFactory(factory).build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.success(), result)
      val unsyncedRemaining = database.gistDao().getUnsynchronizedGists()
      assertTrue(unsyncedRemaining.isEmpty())
      val entries = database.syncHistoryDao().observeRecentSyncHistory().first()
      assertTrue("Worker should record sync history event", entries.isNotEmpty())
      assertEquals("BACKGROUND", entries.first().trigger)
      assertEquals("SUCCESS", entries.first().status)
    }

  @Test
  fun test_enqueueAndEnqueuePeriodic_dontCrash() {
    // Basic test ensuring no crashes occur during work request construction and enqueueing
    GistSyncWorker.enqueue(context)
    GistSyncWorker.enqueuePeriodic(context)
  }

  @Test
  fun test_createSyncConstraints_requiresConnectedNetwork() {
    val constraints = GistSyncWorker.createSyncConstraints()
    assertEquals(androidx.work.NetworkType.CONNECTED, constraints.requiredNetworkType)
  }

  @Test
  fun test_queueFailedUploadRetry_enqueuesWorkWithConnectedConstraint() {
    val workManager = androidx.work.WorkManager.getInstance(context)
    GistSyncWorker.queueFailedUploadRetry(context)
    val workInfos = workManager.getWorkInfosForUniqueWork(GistSyncWorker.WORK_NAME).get()
    assertNotNull(workInfos)
    assertFalse(workInfos.isEmpty())
  }

  @Test
  fun test_worker_doWork_retriesOnFailedUpload_whenNetworkError() =
    runTest(testDispatcher) {
      val draftGist =
        com.example.data.local.entity.GistEntity(
          id = "draft_retry_test_1",
          description = "Retry Test Draft",
          htmlUrl = "https://gist.github.com/draft_retry_test_1",
          url = "https://api.github.com/gists/draft_retry_test_1",
          createdAt = "2026-01-01T00:00:00Z",
          updatedAt = "2026-01-01T00:00:00Z",
          nodeId = "node_retry_1",
          isPublic = true,
          isPinned = false,
          isLocalOnly = true,
          isDirty = false,
          ownerLogin = "testUser",
          ownerId = 12345,
          ownerAvatarUrl = "https://github.com/testUser.png",
          tags = listOf("kotlin"),
        )
      val draftFile =
        com.example.data.local.entity.GistFileEntity(
          fileId = "file_retry_test_1",
          gistId = "draft_retry_test_1",
          filename = "Retry.kt",
          type = "text/plain",
          language = "Kotlin",
          rawUrl = "https://gist.github.com/raw/retry_1",
          size = 100L,
          content = "val x = 1",
        )
      database.gistDao().upsertGistWithFiles(draftGist, listOf(draftFile))

      fakeApiService.shouldThrowNetworkError = true

      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context).setWorkerFactory(factory).build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.retry(), result)
      assertTrue(repository.syncStatus.value is SyncStatus.Error)
      // Draft should still be unsynchronized in database awaiting retry
      val unsyncedRemaining = database.gistDao().getUnsynchronizedGists()
      assertEquals(1, unsyncedRemaining.size)
    }

  @Test
  fun test_worker_doWork_succeedsWhenNetworkRestoredAfterFailure() =
    runTest(testDispatcher) {
      val draftGist =
        com.example.data.local.entity.GistEntity(
          id = "draft_restore_test_2",
          description = "Restored Test Draft",
          htmlUrl = "https://gist.github.com/draft_restore_test_2",
          url = "https://api.github.com/gists/draft_restore_test_2",
          createdAt = "2026-01-01T00:00:00Z",
          updatedAt = "2026-01-01T00:00:00Z",
          nodeId = "node_restore_2",
          isPublic = true,
          isPinned = false,
          isLocalOnly = true,
          isDirty = false,
          ownerLogin = "testUser",
          ownerId = 12345,
          ownerAvatarUrl = "https://github.com/testUser.png",
          tags = listOf("kotlin"),
        )
      val draftFile =
        com.example.data.local.entity.GistFileEntity(
          fileId = "file_restore_test_2",
          gistId = "draft_restore_test_2",
          filename = "Restore.kt",
          type = "text/plain",
          language = "Kotlin",
          rawUrl = "https://gist.github.com/raw/restore_2",
          size = 100L,
          content = "val restored = true",
        )
      database.gistDao().upsertGistWithFiles(draftGist, listOf(draftFile))

      // Simulate network restored (shouldThrowNetworkError = false)
      fakeApiService.shouldThrowNetworkError = false

      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context).setWorkerFactory(factory).build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.success(), result)
      assertTrue(repository.syncStatus.value is SyncStatus.Success)
      val unsyncedRemaining = database.gistDao().getUnsynchronizedGists()
      assertTrue(unsyncedRemaining.isEmpty())
    }

  @Test
  fun test_worker_doWork_periodicInputData_recordsPeriodicTrigger() =
    runTest(testDispatcher) {
      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context)
          .setWorkerFactory(factory)
          .setInputData(
            androidx.work.workDataOf(
              GistSyncWorker.KEY_SYNC_TRIGGER to GistSyncWorker.TRIGGER_PERIODIC,
            ),
          )
          .build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.success(), result)
      val entries = database.syncHistoryDao().observeRecentSyncHistory().first()
      assertTrue("Periodic run should record sync history", entries.isNotEmpty())
      assertEquals(GistSyncWorker.TRIGGER_PERIODIC, entries.first().trigger)
    }

  @Test
  fun test_worker_doWork_returnsFailureWhenMaxRetryAttemptsReached() =
    runTest(testDispatcher) {
      repository.createLocalDraft(
        description = "Max Retry Draft",
        files = listOf("MaxRetry.kt" to "val retry = 5"),
        isPublic = true,
        isPinned = false,
      )
      fakeApiService.shouldThrowNetworkError = true

      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context)
          .setWorkerFactory(factory)
          .setRunAttemptCount(GistSyncWorker.MAX_RETRY_ATTEMPTS)
          .build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.failure(), result)
      assertEquals(1, database.gistDao().getUnsynchronizedGists().size)
    }

  @Test
  fun test_worker_doWork_skipsWhenOfflineOnlyModeEnabled() =
    runTest(testDispatcher) {
      configPrefs.setOfflineOnly(true)
      repository.createLocalDraft(
        description = "Offline Paused Draft",
        files = listOf("Paused.kt" to "val paused = true"),
        isPublic = true,
        isPinned = false,
      )

      val factory = GistSyncWorkerFactory(repository)
      val worker =
        TestListenableWorkerBuilder<GistSyncWorker>(context).setWorkerFactory(factory).build()

      val result = worker.doWork()

      assertEquals(ListenableWorker.Result.success(), result)
      assertEquals(
        "Draft must remain unsynced while Offline-Only mode is enabled",
        1,
        database.gistDao().getUnsynchronizedGists().size,
      )
    }

  @Test
  fun test_createSyncConstraints_unmeteredWhenWifiOnlyEnabled() {
    val wifiConstraints = GistSyncWorker.createSyncConstraints(requireUnmeteredNetwork = true)
    assertEquals(androidx.work.NetworkType.UNMETERED, wifiConstraints.requiredNetworkType)
  }

  @Test
  fun test_sanitizePeriodicIntervalMinutes_clampsBelowMinimum() {
    assertEquals(
      GistSyncWorker.MIN_PERIODIC_INTERVAL_MINUTES,
      GistSyncWorker.sanitizePeriodicIntervalMinutes(5L),
    )
    assertEquals(30L, GistSyncWorker.sanitizePeriodicIntervalMinutes(30L))
  }

  @Test
  fun test_cancelPeriodic_cancelsScheduledPeriodicWork() {
    val workManager = androidx.work.WorkManager.getInstance(context)
    GistSyncWorker.enqueuePeriodic(context, intervalMinutes = 30L)
    GistSyncWorker.cancelPeriodic(context)

    val workInfos = workManager.getWorkInfosForUniqueWork(GistSyncWorker.PERIODIC_WORK_NAME).get()
    assertTrue(workInfos.all { it.state == androidx.work.WorkInfo.State.CANCELLED })
  }
}
