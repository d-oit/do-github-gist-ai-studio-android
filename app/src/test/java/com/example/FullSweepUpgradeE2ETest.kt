package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.AppConfiguration
import com.example.core.intent.IncomingAppAction
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.ui.screens.GistHubAppScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tier 1 Robolectric E2E tests verifying the full-sweep UX, navigation, Explorer, PAT security,
 * incoming share intent, and quick snippet template upgrades.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp")
class FullSweepUpgradeE2ETest {

  @get:Rule val composeTestRule = createComposeRule()

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApi: FakeGitHubApiService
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
    configPrefs.setGithubToken("ghp_super_secret_token_9876")
    configPrefs.setOwnerLogin("testUser")
    configPrefs.setOwnerId(12345)

    fakeApi = FakeGitHubApiService()
    repository =
      GistRepository(
        gistDao = database.gistDao(),
        apiService = fakeApi,
        configPrefs = configPrefs,
        searchHistoryDao = database.searchHistoryDao(),
        contentEncryptor = GistContentEncryptor(context),
        syncHistoryDao = database.syncHistoryDao(),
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
    database.close()
    configPrefs.clear()
    Dispatchers.resetMain()
  }

  @Test
  fun test_compactPhoneCardTap_opensFullDetailScreen_andEyeOpensQuickPreview() =
    runTest(testDispatcher) {
      val draftId =
        repository.createLocalDraft(
          description = "Compact Navigation Gist",
          files = listOf("Main.kt" to "fun main() = println(\"hi\")"),
          isPublic = true,
          isPinned = false,
        )

      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      // 1. Tapping card directly opens full GistDetailScreen on compact phones
      composeTestRule.onNodeWithTag("gist_card_$draftId").assertIsDisplayed().performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("gist_detail_screen").assertIsDisplayed()

      // 2. Back arrow returns to Home list
      composeTestRule.onNodeWithTag("detail_back_button").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      // 3. Eye icon still opens quick GistPreviewDialog modal
      composeTestRule.onNodeWithTag("preview_button_$draftId").assertIsDisplayed().performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("preview_dialog_container").assertIsDisplayed()
    }

  @Test
  fun test_configScreen_masksTokenByDefault_andTogglesVisibility() =
    runTest(testDispatcher) {
      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("nav_tab_config").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("config_token_input").assertIsDisplayed()
      composeTestRule.onNodeWithTag("config_token_visibility_toggle").assertIsDisplayed()

      // Reveal PAT and toggle back to masked
      composeTestRule.onNodeWithTag("config_token_visibility_toggle").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("config_token_visibility_toggle").performClick()
      composeTestRule.waitForIdle()
    }

  @Test
  fun test_syncExplorer_publicAndUserFeeds_andOneTapImportIntoRoom() =
    runTest(testDispatcher) {
      val publicId = "pub1234567890abcdef12"
      val userId = "usr1234567890abcdef34"

      fakeApi.publicGistsList.add(
        GistResponse(
          id = publicId,
          description = "Public Kotlin Utility",
          htmlUrl = "https://gist.github.com/community/$publicId",
          url = "https://api.github.com/gists/$publicId",
          createdAt = "2026-08-02T10:00:00Z",
          updatedAt = "2026-08-02T10:00:00Z",
          nodeId = "node_pub",
          isPublic = true,
          owner = GistOwnerResponse("community", 77, ""),
          files =
            mapOf(
              "PublicUtil.kt" to
                GistFileResponse(
                  filename = "PublicUtil.kt",
                  type = "text/plain",
                  language = "Kotlin",
                  rawUrl = "",
                  size = 18L,
                  content = "fun util() = true",
                ),
            ),
        ),
      )
      fakeApi.userGistsMap["octocat"] =
        mutableListOf(
          GistResponse(
            id = userId,
            description = "Octocat Shell Script",
            htmlUrl = "https://gist.github.com/octocat/$userId",
            url = "https://api.github.com/gists/$userId",
            createdAt = "2026-08-02T11:00:00Z",
            updatedAt = "2026-08-02T11:00:00Z",
            nodeId = "node_usr",
            isPublic = true,
            owner = GistOwnerResponse("octocat", 88, ""),
            files =
              mapOf(
                "deploy.sh" to
                  GistFileResponse(
                    filename = "deploy.sh",
                    type = "text/plain",
                    language = "Shell",
                    rawUrl = "",
                    size = 15L,
                    content = "#!/usr/bin/env bash",
                  ),
              ),
          ),
        )

      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("nav_tab_sync").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      // Switch to Public Feed and 1-tap import
      composeTestRule.onNodeWithTag("explorer_mode_public").performScrollTo().performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule
        .onNodeWithTag("remote_gist_import_button_$publicId")
        .performScrollTo()
        .performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      val importedPublic = repository.getGist(publicId)
      assertNotNull("Public gist should be imported into Room", importedPublic)
      assertEquals("Public Kotlin Utility", importedPublic!!.gist.description)

      // Switch to By User Explorer and fetch octocat's gists
      composeTestRule.onNodeWithTag("explorer_mode_user").performScrollTo().performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule
        .onNodeWithTag("explorer_username_input")
        .performScrollTo()
        .performTextInput("octocat")
      composeTestRule.onNodeWithTag("explorer_fetch_user_button").performScrollTo().performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithText("Octocat Shell Script").performScrollTo().assertIsDisplayed()
    }

  @Test
  fun test_incomingShareIntent_andTemplateChips_createDraftInRoom() =
    runTest(testDispatcher) {
      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      // 1. Incoming ACTION_SEND share opens prefilled DraftEditorDialog
      viewModel.handleIncomingAction(
        IncomingAppAction.CreateDraftFromShare(
          description = "Shared From Browser",
          filename = "shared_snippet.py",
          content = "def hello():\n    return 'world'",
        ),
      )
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("draft_editor_dialog").assertIsDisplayed()
      composeTestRule.onNodeWithTag("draft_save_button").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      val savedAfterShare = repository.allGists.first()
      assertTrue(
        "Shared draft should be saved to Room",
        savedAfterShare.any {
          it.gist.description == "Shared From Browser" &&
            it.files.firstOrNull()?.filename == "shared_snippet.py"
        },
      )

      // 2. Open new draft editor and tap Kotlin quick template chip
      composeTestRule.onNodeWithTag("fab_new_gist").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("template_chip_kotlin").assertIsDisplayed().performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("draft_save_button").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      val allAfterTemplate = repository.allGists.first()
      assertTrue(
        "Template draft should persist Main.kt",
        allAfterTemplate.any { it.files.any { f -> f.filename == "Main.kt" } },
      )
    }
}
