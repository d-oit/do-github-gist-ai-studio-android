package com.example

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.dao.GistDao
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.importGistById
import com.example.data.repository.parseGistId
import com.example.ui.components.DirectImportDialog
import com.example.ui.components.GistHubTopAppBar
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.importGistById
import com.example.ui.viewmodel.toggleOfflineOnly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DirectImportTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var gistDao: GistDao
  private lateinit var apiService: FakeGitHubApiService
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
    apiService = FakeGitHubApiService()
    configPrefs = ConfigPrefs(context)
    repository =
      GistRepository(gistDao = gistDao, apiService = apiService, configPrefs = configPrefs)
    viewModel =
      GistViewModel(
        repository = repository,
        configPrefs = configPrefs,
        appConfiguration = com.example.core.config.AppConfigurationImpl(),
      )
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
  }

  @Test
  fun testParseGistId_variousFormats() {
    // Standard web URL
    assertEquals(
      "6cad326836d38bd3a7ae",
      parseGistId("https://gist.github.com/octocat/6cad326836d38bd3a7ae"),
    )
    // URL without username
    assertEquals("6cad326836d38bd3a7ae", parseGistId("http://gist.github.com/6cad326836d38bd3a7ae"))
    // URL without scheme
    assertEquals(
      "6cad326836d38bd3a7ae",
      parseGistId("gist.github.com/octocat/6cad326836d38bd3a7ae"),
    )
    // Raw hex ID
    assertEquals("6cad326836d38bd3a7ae", parseGistId("6cad326836d38bd3a7ae"))
    assertEquals(
      "f852b75f8f94e9f9024b3b190f84501a",
      parseGistId("   f852b75f8f94e9f9024b3b190f84501a   "),
    )

    // Invalid formats
    assertNull(parseGistId(""))
    assertNull(parseGistId("   "))
    assertNull(parseGistId("invalid-url-with-special!@#"))
    assertNull(parseGistId("https://github.com/octocat/repo"))
  }

  @Test
  fun testRepositoryImportGistById_success() =
    runTest(testDispatcher) {
      val testGistId = "a1b2c3d4e5f678901234"
      val fakeRemoteGist =
        GistResponse(
          id = testGistId,
          description = "Public Snippet from GitHub",
          htmlUrl = "https://gist.github.com/$testGistId",
          url = "https://api.github.com/gists/$testGistId",
          createdAt = "2026-08-01T10:00:00Z",
          updatedAt = "2026-08-01T12:00:00Z",
          nodeId = "node_imported",
          isPublic = true,
          owner = GistOwnerResponse(login = "author", id = 999, avatarUrl = ""),
          files =
            mapOf(
              "Snippet.kt" to
                GistFileResponse(
                  filename = "Snippet.kt",
                  type = "text/plain",
                  language = "Kotlin",
                  rawUrl = "https://gist.github.com/raw/$testGistId",
                  size = 42L,
                  content = "fun importedCode() = Unit",
                ),
            ),
        )
      apiService.gistsList.add(fakeRemoteGist)

      // Import via URL
      val result = repository.importGistById("https://gist.github.com/author/$testGistId")
      assertTrue("Import should succeed", result.isSuccess)

      val importedGist = result.getOrNull()
      assertNotNull(importedGist)
      assertEquals(testGistId, importedGist?.gist?.id)
      assertEquals("Public Snippet from GitHub", importedGist?.gist?.description)
      assertFalse(importedGist!!.gist.isLocalOnly)
      assertFalse(importedGist.gist.isDirty)
      assertEquals(1, importedGist.files.size)
      assertEquals("Snippet.kt", importedGist.files[0].filename)
      assertEquals("fun importedCode() = Unit", importedGist.files[0].content)

      // Verify it exists in Room database flow
      val dbGists = repository.allGists.first()
      assertEquals(1, dbGists.size)
      assertEquals(testGistId, dbGists[0].gist.id)
    }

  @Test
  fun testRepositoryImportGistById_notFound() =
    runTest(testDispatcher) {
      val result = repository.importGistById("nonexistent1234567890")
      assertTrue("Import for non-existent gist should fail", result.isFailure)
    }

  @Test
  fun testViewModelImportGistById_offlineOnlyMode() =
    runTest(testDispatcher) {
      viewModel.toggleOfflineOnly() // Enable offline only
      var callbackCalled = false
      var callbackSuccess = true
      var callbackError: String? = null

      viewModel.importGistById("6cad326836d38bd3a7ae") { success, error ->
        callbackCalled = true
        callbackSuccess = success
        callbackError = error
      }

      assertTrue(callbackCalled)
      assertFalse(callbackSuccess)
      assertEquals("Cannot import while in Offline-Only mode.", callbackError)
    }

  @Test
  fun testDirectImportDialog_uiInteraction() {
    var dismissed = false
    var importedQuery = ""

    composeTestRule.setContent {
      MyApplicationTheme {
        DirectImportDialog(
          isImporting = false,
          onDismiss = { dismissed = true },
          onImport = { importedQuery = it },
        )
      }
    }

    composeTestRule.onNodeWithTag("direct_import_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("import_gist_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_paste_clipboard").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_cancel_import").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_submit_import").assertIsDisplayed()

    // Cancel click
    composeTestRule.onNodeWithTag("btn_cancel_import").performClick()
    assertTrue(dismissed)

    // Type valid ID and click submit
    composeTestRule
      .onNodeWithTag("import_gist_input")
      .performTextInput("f852b75f8f94e9f9024b3b190f84501a")
    composeTestRule.onNodeWithTag("btn_submit_import").performClick()
    assertEquals("f852b75f8f94e9f9024b3b190f84501a", importedQuery)
  }

  @Test
  fun testGistHubTopAppBar_directImportButton() {
    var importClicked = false

    composeTestRule.setContent {
      MyApplicationTheme {
        GistHubTopAppBar(
          isSearchExpanded = false,
          onToggleSearch = {},
          searchQuery = "",
          onSearchQueryChange = {},
          isRefreshing = false,
          onRefresh = {},
          onDirectImportClick = { importClicked = true },
        )
      }
    }

    composeTestRule.onNodeWithTag("direct_import_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("direct_import_button").performClick()
    assertTrue("Direct import top bar button should invoke callback", importClicked)
  }
}
