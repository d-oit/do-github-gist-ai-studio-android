package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.dao.SyncHistoryDao
import com.example.data.local.entity.SyncHistoryEntity
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncHistoryTest {
  private lateinit var database: AppDatabase
  private lateinit var syncHistoryDao: SyncHistoryDao
  private lateinit var repository: GistRepository
  private lateinit var fakeApiService: FakeGitHubApiService

  @Before
  fun setup() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    database =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    syncHistoryDao = database.syncHistoryDao()
    fakeApiService = FakeGitHubApiService()

    val configPrefs = ConfigPrefs(context)

    repository =
      GistRepository(
        gistDao = database.gistDao(),
        apiService = fakeApiService,
        configPrefs = configPrefs,
        searchHistoryDao = database.searchHistoryDao(),
        syncHistoryDao = syncHistoryDao,
      )
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun testInsertAndObserveSyncHistory() = runBlocking {
    val event =
      SyncHistoryEntity(
        timestamp = 1000L,
        status = "SUCCESS",
        message = "Successfully synchronized 3 items",
        syncedCount = 3,
        failedCount = 0,
        cachedGistsCount = 5,
        trigger = "MANUAL",
      )
    val id = syncHistoryDao.insertSyncEvent(event)
    assertTrue(id > 0)

    val history = syncHistoryDao.observeRecentSyncHistory().first()
    assertEquals(1, history.size)
    assertEquals("SUCCESS", history[0].status)
    assertEquals(3, history[0].syncedCount)
    assertEquals(5, history[0].cachedGistsCount)
    assertEquals("MANUAL", history[0].trigger)
  }

  @Test
  fun testRecordSyncEventViaRepository() = runBlocking {
    repository.recordSyncEvent(
      status = "FAILURE",
      message = "Network timeout communicating with GitHub",
      syncedCount = 0,
      failedCount = 2,
      cachedCount = 4,
      trigger = "BACKGROUND",
    )

    val history = repository.syncHistory.first()
    assertEquals(1, history.size)
    assertEquals("FAILURE", history[0].status)
    assertEquals(2, history[0].failedCount)
    assertEquals(4, history[0].cachedGistsCount)
    assertEquals("BACKGROUND", history[0].trigger)
  }

  @Test
  fun testDeleteSyncEventById() = runBlocking {
    val id1 =
      syncHistoryDao.insertSyncEvent(
        SyncHistoryEntity(
          timestamp = 1000L,
          status = "SUCCESS",
          message = "Event 1",
          cachedGistsCount = 2,
        ),
      )
    val id2 =
      syncHistoryDao.insertSyncEvent(
        SyncHistoryEntity(
          timestamp = 2000L,
          status = "SUCCESS",
          message = "Event 2",
          cachedGistsCount = 2,
        ),
      )

    val listBefore = syncHistoryDao.observeRecentSyncHistory().first()
    assertEquals(2, listBefore.size)

    repository.deleteSyncEvent(id1)
    val listAfter = repository.syncHistory.first()
    assertEquals(1, listAfter.size)
    assertEquals(id2, listAfter[0].id)
  }

  @Test
  fun testClearAllSyncHistory() = runBlocking {
    repository.recordSyncEvent(status = "SUCCESS", message = "One", cachedCount = 1)
    repository.recordSyncEvent(status = "FAILURE", message = "Two", cachedCount = 1)

    assertEquals(2, repository.syncHistory.first().size)

    repository.clearSyncHistory()
    assertEquals(0, repository.syncHistory.first().size)
  }
}
