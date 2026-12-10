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
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.saveResponseToDb
import com.example.data.repository.syncWithGitHub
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tier 1 E2E tests covering newly wired UI flows and sync/security fixes:
 * 1. Remote timestamp divergence conflict detection & ConflictResolutionDialog in GistHubAppScreen
 * 2. Sync history persistence and rendering in SyncScreen
 * 3. Direct Import toolbar trigger -> DirectImportDialog -> Room persistence
 * 4. Vault bulk tagging and bulk delete confirmation dialogs
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class WiredFeaturesAndFixesE2ETest {

  private val testDispatcher = StandardTestDispatcher()

  @get:Rule val composeTestRule = createComposeRule()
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
    configPrefs.setGithubToken("ghp_e2e_wired_features_token")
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
  fun test_remoteConflictDetectedDuringSync_displaysDialogAndResolvesKeepLocal() =
    runTest(testDispatcher) {
      val gistId = "a1b2c3d4e5f6a1b2c3d4"
      val initialRemote =
        GistResponse(
          id = gistId,
          description = "Initial synced gist",
          htmlUrl = "https://gist.github.com/testUser/$gistId",
          url = "https://api.github.com/gists/$gistId",
          createdAt = "2026-07-09T09:00:00Z",
          updatedAt = "2026-07-09T09:00:00Z",
          nodeId = "node_1",
          isPublic = true,
          owner = GistOwnerResponse("testUser", 12345, ""),
          files =
            mapOf(
              "main.kt" to
                GistFileResponse(
                  filename = "main.kt",
                  type = "text/plain",
                  language = "Kotlin",
                  rawUrl = "",
                  size = 10L,
                  content = "val v = 1",
                ),
            ),
        )
      repository.saveResponseToDb(
        response = initialRemote,
        isPinned = false,
        isLocalOnly = false,
        isDirty = false,
      )

      // 1. User edits locally offline
      repository.updateGistLocal(
        id = gistId,
        description = "Local edit",
        files = listOf("main.kt" to "val v = 2 // local"),
        isPublic = true,
        isPinned = false,
        tags = listOf("kotlin"),
      )

      // 2. Meanwhile remote Gist was modified on GitHub with a newer updatedAt
      fakeApi.gistsList.add(
        initialRemote.copy(
          description = "Remote edit",
          updatedAt = "2026-07-09T12:30:00Z",
          files =
            mapOf(
              "main.kt" to
                GistFileResponse(
                  filename = "main.kt",
                  type = "text/plain",
                  language = "Kotlin",
                  rawUrl = "",
                  size = 20L,
                  content = "val v = 99 // remote",
                ),
            ),
        ),
      )

      // 3. Sync runs and detects divergence instead of clobbering remote
      val syncResult = repository.syncWithGitHub(trigger = "MANUAL")
      assertTrue("Sync should pause with conflict", syncResult.isFailure)
      assertNotNull("Active conflict must be set", repository.activeConflict.value)

      // 4. GistHubAppScreen automatically renders ConflictResolutionDialog
      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("conflict_resolution_dialog").assertIsDisplayed()

      // 5. User chooses Keep Local
      composeTestRule.onNodeWithTag("btn_conflict_keep_local").performScrollTo().performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      assertNull("Conflict should be cleared after resolution", repository.activeConflict.value)
      val resolvedLocal = repository.getGist(gistId)
      assertNotNull(resolvedLocal)
      assertFalse(resolvedLocal!!.gist.isDirty)
      assertEquals("val v = 2 // local", resolvedLocal.files.first().content)
      assertEquals(listOf("kotlin"), resolvedLocal.gist.tags)
      assertEquals("val v = 2 // local", fakeApi.getGist(gistId).files?.get("main.kt")?.content)
    }

  @Test
  fun test_directImportDialog_wiredInTopAppBar_importsGistIntoRoom() =
    runTest(testDispatcher) {
      val targetGistId = "abcdef0123456789abcd"
      fakeApi.gistsList.add(
        GistResponse(
          id = targetGistId,
          description = "Directly Imported Snippet",
          htmlUrl = "https://gist.github.com/octocat/$targetGistId",
          url = "https://api.github.com/gists/$targetGistId",
          createdAt = "2026-08-01T10:00:00Z",
          updatedAt = "2026-08-01T10:00:00Z",
          nodeId = "node_imp",
          isPublic = true,
          owner = GistOwnerResponse("octocat", 99, ""),
          files =
            mapOf(
              "imported.py" to
                GistFileResponse(
                  filename = "imported.py",
                  type = "text/plain",
                  language = "Python",
                  rawUrl = "",
                  size = 14L,
                  content = "print('hello')",
                ),
            ),
        ),
      )

      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("direct_import_button").assertIsDisplayed().performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("direct_import_dialog").assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("import_gist_input")
        .performTextInput("https://gist.github.com/octocat/$targetGistId")
      composeTestRule.onNodeWithTag("btn_submit_import").performClick()

      advanceUntilIdle()
      composeTestRule.waitForIdle()

      val imported = repository.getGist(targetGistId)
      assertNotNull("Imported gist should be saved in Room", imported)
      assertEquals("Directly Imported Snippet", imported!!.gist.description)
      assertEquals("print('hello')", imported.files.first().content)
    }

  @Test
  fun test_syncHistoryRecordedAndDisplayedInSyncScreen() =
    runTest(testDispatcher) {
      repository.createLocalDraft(
        description = "History Draft",
        files = listOf("history.kt" to "val h = 1"),
        isPublic = true,
        isPinned = false,
      )

      val result = repository.syncWithGitHub(trigger = "MANUAL")
      assertTrue(result.isSuccess)

      val historyEntries = database.syncHistoryDao().observeRecentSyncHistory().first()
      assertTrue("Sync history should have recorded entry", historyEntries.isNotEmpty())
      assertEquals("SUCCESS", historyEntries.first().status)

      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("tab_sync").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("sync_history_container").performScrollTo().assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("sync_history_item_${historyEntries.first().id}")
        .performScrollTo()
        .assertIsDisplayed()
    }

  @Test
  fun test_vaultBulkTagAndDeleteDialogs_workEndToEnd() =
    runTest(testDispatcher) {
      val draftId =
        repository.createLocalDraft(
          description = "Bulk Target Draft",
          files = listOf("bulk.kt" to "val b = 1"),
          isPublic = false,
          isPinned = false,
        )

      composeTestRule.setContent { MyApplicationTheme { GistHubAppScreen(viewModel) } }
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("tab_vault").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      // Enable multiselect and select the draft
      composeTestRule.onNodeWithTag("btn_vault_toggle_multiselect").performClick()
      composeTestRule.onNodeWithTag("checkbox_select_$draftId").performClick()

      // Bulk Tag via GistBatchTagDialog
      composeTestRule.onNodeWithTag("btn_bulk_tag").performClick()
      composeTestRule.onNodeWithTag("dialog_bulk_tag").assertIsDisplayed()
      composeTestRule.onNodeWithTag("input_bulk_tag").performTextInput("archived")
      composeTestRule.onNodeWithTag("btn_confirm_bulk_tag").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      val taggedGist = repository.getGist(draftId)
      assertNotNull(taggedGist)
      assertTrue(
        "Tag should be applied via bulk dialog",
        taggedGist!!.gist.tags.contains("archived"),
      )

      // Bulk Delete via GistBatchDeleteDialog confirmation
      composeTestRule.onNodeWithTag("btn_bulk_delete").performClick()
      composeTestRule.onNodeWithTag("dialog_bulk_delete").assertIsDisplayed()
      composeTestRule.onNodeWithTag("btn_confirm_bulk_delete").performClick()
      advanceUntilIdle()
      composeTestRule.waitForIdle()

      assertNull(
        "Draft should be deleted after confirming bulk delete",
        repository.getGist(draftId),
      )
      composeTestRule.onNodeWithText("No offline changes or local drafts.").assertIsDisplayed()
    }
}
