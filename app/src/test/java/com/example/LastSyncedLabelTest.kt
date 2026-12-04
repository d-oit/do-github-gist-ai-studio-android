package com.example

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.data.repository.SyncStatus
import com.example.ui.components.GistListView
import com.example.ui.components.formatLastSynced
import com.example.ui.screens.HomeScreen
import com.example.ui.viewmodel.GistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LastSyncedLabelTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApiService: FakeGitHubApiService
  private lateinit var repository: GistRepository
  private lateinit var viewModel: GistViewModel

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
    configPrefs.setGithubToken("ghp_test_token_last_synced")

    fakeApiService = FakeGitHubApiService()

    repository =
      GistRepository(
        gistDao = database.gistDao(),
        apiService = fakeApiService,
        configPrefs = configPrefs,
      )

    viewModel =
      GistViewModel(
        repository = repository,
        configPrefs = configPrefs,
        appConfiguration =
          object : com.example.core.config.AppConfiguration {
            override fun geminiApiKeyOrNull(): String? = "fake_key"
          },
      )
  }

  @After
  fun tearDown() {
    database.close()
    configPrefs.clear()
    Dispatchers.resetMain()
  }

  @Test
  fun testFormatLastSynced_returnsNeverForZeroOrNegative() {
    assertEquals("Never", formatLastSynced(0L))
    assertEquals("Never", formatLastSynced(-100L))
  }

  @Test
  fun testFormatLastSynced_formatsValidTimestamp() {
    val timestamp = 1714000000000L
    val formatted = formatLastSynced(timestamp)
    assertNotEquals("Never", formatted)
  }

  @Test
  fun homeScreen_rendersLastSyncedNever_whenSyncTimeIsZero() {
    composeTestRule.setContent {
      HomeScreen(
        gists = emptyList(),
        searchQuery = "",
        onSearchQueryChange = {},
        lastSyncTime = 0L,
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    composeTestRule.onNodeWithTag("last_synced_label").assertIsDisplayed()
    composeTestRule.onNodeWithTag("last_synced_timestamp").assertIsDisplayed()
    composeTestRule.onNodeWithText("Last Synced: Never").assertIsDisplayed()
  }

  @Test
  fun homeScreen_rendersFormattedTimestamp_whenSyncTimeIsProvided() {
    val timestamp = 1714000000000L
    val expectedText = "Last Synced: ${formatLastSynced(timestamp)}"

    composeTestRule.setContent {
      HomeScreen(
        gists = emptyList(),
        searchQuery = "",
        onSearchQueryChange = {},
        lastSyncTime = timestamp,
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    composeTestRule.onNodeWithTag("last_synced_label").assertIsDisplayed()
    composeTestRule.onNodeWithTag("last_synced_timestamp").assertIsDisplayed()
    composeTestRule.onNodeWithText(expectedText).assertIsDisplayed()
  }

  @Test
  fun homeScreen_updatesLastSyncedAutomatically_afterBackgroundSync() = runTest {
    composeTestRule.setContent {
      val lastSyncTime by viewModel.lastSyncTime.collectAsState()
      HomeScreen(
        gists = emptyList(),
        searchQuery = "",
        onSearchQueryChange = {},
        lastSyncTime = lastSyncTime,
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    // Initial state without sync
    composeTestRule.onNodeWithText("Last Synced: Never").assertIsDisplayed()

    // Simulate successful background sync operation
    val syncTimestamp = 1715000000000L
    val expectedSyncText = "Last Synced: ${formatLastSynced(syncTimestamp)}"

    repository.updateSyncStatus(
      SyncStatus.Success("Synced successfully via background worker", syncTimestamp),
    )

    testDispatcher.scheduler.advanceUntilIdle()
    composeTestRule.waitForIdle()

    // Assert that the label automatically updated after background sync
    composeTestRule.onNodeWithTag("last_synced_timestamp").assertTextContains(expectedSyncText)
  }

  @Test
  fun gistListView_displaysLastSyncedLabel_atTopOfList() {
    val timestamp = 1715500000000L
    val expectedText = "Last Synced: ${formatLastSynced(timestamp)}"

    composeTestRule.setContent { GistListView(gists = emptyList(), lastSyncTime = timestamp) }

    composeTestRule.onNodeWithTag("last_synced_label").assertIsDisplayed()
    composeTestRule.onNodeWithTag("last_synced_timestamp").assertTextContains(expectedText)
  }
}
