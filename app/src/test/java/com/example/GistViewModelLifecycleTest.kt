package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.AppConfigurationImpl
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.data.repository.SyncStatus
import com.example.di.RepositoryModule
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.GistViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GistViewModelLifecycleTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var repository: GistRepository
  private lateinit var viewModel: GistViewModel

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()
    configPrefs = ConfigPrefs(context)
    val fakeApi = FakeGitHubApiService()

    repository =
      RepositoryModule.provideGistRepository(
        gistDao = db.gistDao(),
        apiService = fakeApi,
        configPrefs = configPrefs,
      )

    val factory = GistViewModelFactory(repository, configPrefs, AppConfigurationImpl())
    viewModel = factory.create(GistViewModel::class.java)
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
    ShadowLooper.idleMainLooper()
  }

  @Test
  fun viewModel_instantiatesViaFactoryWithoutHiltAnnotations() {
    assertNotNull(viewModel)
    assertNotNull(viewModel.repository)
    assertNotNull(viewModel.configPrefs)
  }

  @Test
  fun viewModel_exposesRepositoryStreamsAsStateFlow() =
    runTest(testDispatcher) {
      assertNotNull(viewModel.gists)
      assertNotNull(viewModel.syncStatus)
      assertNotNull(viewModel.allTags)
      assertNotNull(viewModel.activeConflict)

      assertEquals(SyncStatus.Idle, viewModel.syncStatus.value)

      // Start collector to activate SharingStarted.WhileSubscribed
      val tagsJob = launch { viewModel.allTags.collect {} }

      viewModel.createGist(
        description = "Lifecycle StateFlow Test",
        filename = "lifecycle.kt",
        content = "val lifecycle = true",
        isPublic = true,
        isPinned = false,
        tags = listOf("lifecycle", "stateflow"),
      )
      testDispatcher.scheduler.advanceUntilIdle()
      ShadowLooper.idleMainLooper()

      val gists = viewModel.gists.value
      assertEquals(1, gists.size)
      assertEquals("Lifecycle StateFlow Test", gists[0].gist.description)

      val allTags = viewModel.allTags.value
      assertTrue(allTags.contains("lifecycle"))

      tagsJob.cancel()
      testDispatcher.scheduler.advanceUntilIdle()
      ShadowLooper.idleMainLooper()
    }
}
