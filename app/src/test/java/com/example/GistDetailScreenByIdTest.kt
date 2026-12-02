package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.AppConfigurationImpl
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.ui.screens.GistDetailScreen
import com.example.ui.viewmodel.GistViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GistDetailScreenByIdTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var repository: GistRepository
  private lateinit var viewModel: GistViewModel

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()
    configPrefs = ConfigPrefs(context)
    val fakeApi = FakeGitHubApiService()
    repository = GistRepository(db.gistDao(), fakeApi, configPrefs)
    viewModel = GistViewModel(repository, configPrefs, AppConfigurationImpl())
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun gistDetailScreenById_fetchesAndDisplaysFiles() {
    runBlocking {
      val gist =
        GistEntity(
          id = "gist_by_id_test",
          description = "Gist with Multiple Files",
          htmlUrl = "https://gist.github.com/gist_by_id_test",
          url = "https://api.github.com/gists/gist_by_id_test",
          createdAt = "2026-01-01T00:00:00Z",
          updatedAt = "2026-01-01T00:00:00Z",
          nodeId = "node_id_1",
          isPublic = true,
          isPinned = false,
          isLocalOnly = false,
          isDirty = false,
          ownerLogin = "testdev",
          ownerId = 42,
          ownerAvatarUrl = "https://avatars.githubusercontent.com/u/42",
        )
      val file1 =
        GistFileEntity(
          fileId = "file_id_1",
          gistId = "gist_by_id_test",
          filename = "NetworkClient.kt",
          type = "text/plain",
          language = "Kotlin",
          rawUrl = "https://raw.github.com/NetworkClient.kt",
          size = 120L,
          content = "class NetworkClient",
        )
      val file2 =
        GistFileEntity(
          fileId = "file_id_2",
          gistId = "gist_by_id_test",
          filename = "DatabaseHelper.kt",
          type = "text/plain",
          language = "Kotlin",
          rawUrl = "https://raw.github.com/DatabaseHelper.kt",
          size = 150L,
          content = "class DatabaseHelper",
        )
      db.gistDao().upsertGistWithFiles(gist, listOf(file1, file2))
    }

    composeTestRule.setContent {
      GistDetailScreen(gistId = "gist_by_id_test", viewModel = viewModel)
    }

    ShadowLooper.idleMainLooper()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("gist_detail_screen").assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("detail_file_card_NetworkClient.kt"))

    composeTestRule
      .onNodeWithTag("detail_file_card_NetworkClient.kt", useUnmergedTree = true)
      .assertExists()
  }

  @Test
  fun gistDetailScreenById_displaysNotFoundForMissingGist() {
    composeTestRule.setContent {
      GistDetailScreen(gistId = "non_existent_gist_999", viewModel = viewModel)
    }

    ShadowLooper.idleMainLooper()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("gist_not_found").assertIsDisplayed()
    composeTestRule.onNodeWithText("Gist not found").assertIsDisplayed()
  }
}
