package com.example

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.dao.GistDao
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.ui.components.AdaptiveDetailPlaceholder
import com.example.ui.components.AdaptiveDualPaneLayout
import com.example.ui.components.GistHubNavigationRail
import com.example.ui.screens.GistHubAppScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdaptiveLayoutTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var gistDao: GistDao
  private lateinit var repository: GistRepository
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var viewModel: GistViewModel
  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()
    gistDao = db.gistDao()
    configPrefs = ConfigPrefs(context)
    repository = GistRepository(gistDao, FakeGitHubApiService(), configPrefs)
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
    db.close()
    Dispatchers.resetMain()
  }

  @Test
  fun test_navigationRail_rendersTabsAndTriggersSelection() {
    var selectedTab = "home"

    composeTestRule.setContent {
      MyApplicationTheme {
        GistHubNavigationRail(activeTab = selectedTab, onTabSelected = { selectedTab = it })
      }
    }

    composeTestRule.onNodeWithTag("gist_hub_navigation_rail").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rail_tab_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rail_tab_vault").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rail_tab_sync").assertIsDisplayed()
    composeTestRule.onNodeWithTag("rail_tab_config").assertIsDisplayed()

    composeTestRule.onNodeWithTag("rail_tab_vault").performClick()
    assertEquals("vault", selectedTab)

    composeTestRule.onNodeWithTag("rail_tab_config").performClick()
    assertEquals("config", selectedTab)
  }

  @Test
  fun test_adaptiveDetailPlaceholder_rendersContent() {
    composeTestRule.setContent { MyApplicationTheme { AdaptiveDetailPlaceholder() } }

    composeTestRule.onNodeWithTag("adaptive_detail_placeholder").assertIsDisplayed()
    composeTestRule.onNodeWithText("No Gist Selected").assertIsDisplayed()
    composeTestRule
      .onNodeWithText(
        "Select a Gist snippet from the left pane to view files, code diffs, revisions, and discussion comments.",
      )
      .assertIsDisplayed()
  }

  @Test
  fun test_adaptiveDualPaneLayout_rendersBothPanes() {
    composeTestRule.setContent {
      MyApplicationTheme {
        AdaptiveDualPaneLayout(
          listPane = {
            Text("Left List Pane Content", modifier = Modifier.testTag("mock_left_pane"))
          },
          detailPane = {
            Text("Right Detail Pane Content", modifier = Modifier.testTag("mock_right_pane"))
          },
        )
      }
    }

    composeTestRule.onNodeWithTag("adaptive_dual_pane_layout").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mock_left_pane").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mock_right_pane").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "w400dp-h800dp")
  fun test_compactScreen_showsBottomBarAndHidesRail() =
    runTest(testDispatcher) {
      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel = viewModel) } }

      composeTestRule.waitForIdle()

      // In compact mode: bottom bar is visible, rail is NOT visible
      composeTestRule.onNodeWithTag("tab_home").assertExists()
      composeTestRule.onNodeWithTag("gist_hub_navigation_rail").assertDoesNotExist()
      composeTestRule.onNodeWithTag("adaptive_dual_pane_layout").assertDoesNotExist()
    }

  @Test
  @Config(qualifiers = "w1024dp-h1200dp")
  fun test_expandedScreen_showsRailAndDualPaneWithPlaceholder() =
    runTest(testDispatcher) {
      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel = viewModel) } }

      composeTestRule.waitForIdle()

      // In expanded mode: rail is visible, bottom bar is NOT visible
      composeTestRule.onNodeWithTag("gist_hub_navigation_rail").assertIsDisplayed()
      composeTestRule.onNodeWithTag("tab_home").assertDoesNotExist()

      // Dual pane layout is visible
      composeTestRule.onNodeWithTag("adaptive_dual_pane_layout").assertIsDisplayed()
      // Placeholder displayed because no gist is selected
      composeTestRule.onNodeWithTag("adaptive_detail_placeholder").assertIsDisplayed()
    }

  @Test
  @Config(qualifiers = "w1024dp-h1200dp")
  fun test_expandedScreen_selectingGistRendersDetailInRightPane() =
    runTest(testDispatcher) {
      viewModel.createGist(
        description = "Adaptive Test Gist",
        filename = "adaptive_demo.kt",
        content = "fun main() = println(\"Adaptive\")",
        isPublic = true,
        isPinned = false,
      )
      testDispatcher.scheduler.advanceUntilIdle()

      val gists = viewModel.gists.value
      assertEquals(1, gists.size)
      val gistId = gists.first().gist.id

      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel = viewModel) } }

      composeTestRule.waitForIdle()

      // Click the gist item in the left pane
      composeTestRule.onNodeWithTag("gist_card_$gistId").performClick()
      composeTestRule.waitForIdle()

      // Left pane list card is still visible (not full screen takeover)
      composeTestRule.onNodeWithTag("gist_card_$gistId").assertIsDisplayed()
      // Detail pane rendered in right pane
      composeTestRule.onNodeWithTag("gist_detail_screen").assertIsDisplayed()
      // Placeholder should be gone
      composeTestRule.onNodeWithTag("adaptive_detail_placeholder").assertDoesNotExist()
    }

  @Test
  @Config(qualifiers = "w1024dp-h1200dp")
  fun test_expandedScreen_railNavigationSwitchesTabs() =
    runTest(testDispatcher) {
      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel = viewModel) } }

      composeTestRule.waitForIdle()

      // Initial Home screen
      composeTestRule.onNodeWithTag("home_search_bar").assertIsDisplayed()

      // Click Vault on Navigation Rail
      composeTestRule.onNodeWithTag("rail_tab_vault").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("vault_search_bar").assertIsDisplayed()

      // Click Sync on Navigation Rail
      composeTestRule.onNodeWithTag("rail_tab_sync").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("sync_submit_button").assertIsDisplayed()

      // Click Config on Navigation Rail
      composeTestRule.onNodeWithTag("rail_tab_config").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("config_token_input").assertIsDisplayed()
    }
}
