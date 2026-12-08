package com.example

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.dao.GistDao
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.data.repository.batchAddTag
import com.example.data.repository.batchDeleteGists
import com.example.data.repository.batchTogglePin
import com.example.ui.components.GistBatchDeleteDialog
import com.example.ui.components.GistBatchTagDialog
import com.example.ui.components.GistBulkActionBar
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.batchAddTag
import com.example.ui.viewmodel.batchDeleteGists
import com.example.ui.viewmodel.batchTogglePin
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GistBulkOperationsTest {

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
  fun test_repository_batchDeleteGists() =
    runTest(testDispatcher) {
      repository.createLocalDraft("Draft 1", listOf("f1.txt" to "c1"), false, false)
      repository.createLocalDraft("Draft 2", listOf("f2.txt" to "c2"), false, false)
      repository.createLocalDraft("Draft 3", listOf("f3.txt" to "c3"), false, false)

      val all = repository.allGists.first()
      assertEquals(3, all.size)

      val idsToDelete = all.take(2).map { it.gist.id }
      val deletedIdSet = idsToDelete.toSet()
      val expectedRemainingId = all.drop(2).single().gist.id
      val result = repository.batchDeleteGists(idsToDelete)

      assertTrue(result.isSuccess)
      assertEquals(2, result.getOrNull())

      val remaining = repository.allGists.first()
      assertEquals(1, remaining.size)
      assertEquals(expectedRemainingId, remaining.first().gist.id)
      assertFalse(remaining.first().gist.id in deletedIdSet)
    }

  @Test
  fun test_repository_batchTogglePin() =
    runTest(testDispatcher) {
      repository.createLocalDraft("Draft A", listOf("a.txt" to "ca"), false, false)
      repository.createLocalDraft("Draft B", listOf("b.txt" to "cb"), false, false)

      val all = repository.allGists.first()
      val ids = all.map { it.gist.id }

      repository.batchTogglePin(ids, pin = true)

      val pinned = repository.allGists.first()
      assertTrue(pinned.all { it.gist.isPinned })

      repository.batchTogglePin(ids, pin = false)
      val unpinned = repository.allGists.first()
      assertTrue(unpinned.none { it.gist.isPinned })
    }

  @Test
  fun test_repository_batchAddTag() =
    runTest(testDispatcher) {
      repository.createLocalDraft("Draft X", listOf("x.txt" to "cx"), false, false)
      repository.createLocalDraft("Draft Y", listOf("y.txt" to "cy"), false, false)

      val all = repository.allGists.first()
      val ids = all.map { it.gist.id }

      repository.batchAddTag(ids, "android")

      val tagged = repository.allGists.first()
      assertTrue(tagged.all { it.gist.tags.contains("android") })
    }

  @Test
  fun test_viewModel_bulkExtensions() =
    runTest(testDispatcher) {
      viewModel.createGist("Gist 1", "g1.kt", "c1", true, false)
      viewModel.createGist("Gist 2", "g2.kt", "c2", true, false)
      testDispatcher.scheduler.advanceUntilIdle()

      val gists = viewModel.gists.value
      assertEquals(2, gists.size)
      val ids = gists.map { it.gist.id }

      viewModel.batchTogglePin(ids, true)
      testDispatcher.scheduler.advanceUntilIdle()
      assertTrue(viewModel.statusMessage.value?.contains("Pinned 2 gists") == true)

      viewModel.batchAddTag(ids, "release")
      testDispatcher.scheduler.advanceUntilIdle()
      assertTrue(viewModel.statusMessage.value?.contains("Added tag 'release'") == true)

      viewModel.batchDeleteGists(ids)
      testDispatcher.scheduler.advanceUntilIdle()
      assertTrue(viewModel.statusMessage.value?.contains("Deleted 2 gists") == true)
    }

  @Test
  @Config(qualifiers = "w720dp-h1000dp")
  fun test_gistBulkActionBar_rendersAndTriggersCallbacks() {
    var selectAllClicked = false
    var deselectAllClicked = false
    var pinClicked = false
    var starClicked = false
    var tagClicked = false
    var exportClicked = false
    var deleteClicked = false
    var exitClicked = false

    composeTestRule.setContent {
      MyApplicationTheme {
        GistBulkActionBar(
          selectedCount = 2,
          totalCount = 4,
          onSelectAll = { selectAllClicked = true },
          onDeselectAll = { deselectAllClicked = true },
          onBatchPin = { pinClicked = true },
          onBatchStar = { starClicked = true },
          onBatchTag = { tagClicked = true },
          onBatchExport = { exportClicked = true },
          onBatchDelete = { deleteClicked = true },
          onExitSelection = { exitClicked = true },
        )
      }
    }

    composeTestRule.onNodeWithTag("bulk_action_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("bulk_selected_count").assertIsDisplayed()
    composeTestRule.onNodeWithText("2 selected").assertIsDisplayed()

    composeTestRule.onNodeWithTag("btn_bulk_select_all").performClick()
    assertTrue(selectAllClicked)

    composeTestRule.onNodeWithTag("btn_bulk_pin").performClick()
    assertTrue(pinClicked)

    composeTestRule.onNodeWithTag("btn_bulk_star").performClick()
    assertTrue(starClicked)

    composeTestRule.onNodeWithTag("btn_bulk_tag").performClick()
    assertTrue(tagClicked)

    composeTestRule.onNodeWithTag("btn_bulk_export_zip").performClick()
    assertTrue(exportClicked)

    composeTestRule.onNodeWithTag("btn_bulk_delete").performClick()
    assertTrue(deleteClicked)

    composeTestRule.onNodeWithTag("btn_bulk_exit").performClick()
    assertTrue(exitClicked)
  }

  @Test
  fun test_gistBatchDialogs() {
    var appliedTag = ""
    var deleteConfirmed = false

    composeTestRule.setContent {
      MyApplicationTheme {
        GistBatchTagDialog(onConfirm = { appliedTag = it }, onDismiss = {})
        GistBatchDeleteDialog(count = 3, onConfirm = { deleteConfirmed = true }, onDismiss = {})
      }
    }

    composeTestRule.onNodeWithTag("dialog_bulk_tag").assertIsDisplayed()
    composeTestRule.onNodeWithTag("input_bulk_tag").performTextInput("v2.0")
    composeTestRule.onNodeWithTag("btn_confirm_bulk_tag").performClick()
    assertEquals("v2.0", appliedTag)

    composeTestRule.onNodeWithTag("dialog_bulk_delete").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_confirm_bulk_delete").performClick()
    assertTrue(deleteConfirmed)
  }

  @Test
  fun test_vaultScreen_multiselectToggle() =
    runTest(testDispatcher) {
      viewModel.createGist("Vault Draft 1", "d1.txt", "content 1", false, false)
      testDispatcher.scheduler.advanceUntilIdle()

      val gists = viewModel.gists.value
      assertEquals(1, gists.size)
      val gistId = gists.first().gist.id

      composeTestRule.setContent {
        MyApplicationTheme {
          VaultScreen(
            gists = gists,
            searchQuery = "",
            onSearchQueryChange = {},
            onTogglePin = {},
            onToggleStar = {},
            onEdit = {},
            onDelete = {},
            onCreateDraftClick = {},
            onPreview = {},
          )
        }
      }

      composeTestRule.waitForIdle()

      // Bulk action bar is not visible initially
      composeTestRule.onNodeWithTag("bulk_action_bar").assertDoesNotExist()

      // Tap select toggle
      composeTestRule.onNodeWithTag("btn_vault_toggle_multiselect").performClick()
      composeTestRule.waitForIdle()

      // Bulk action bar and card checkbox now exist
      composeTestRule.onNodeWithTag("bulk_action_bar").assertIsDisplayed()
      composeTestRule.onNodeWithTag("checkbox_select_$gistId").assertIsDisplayed()

      // Tap card checkbox to select
      composeTestRule.onNodeWithTag("checkbox_select_$gistId").performClick()
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithText("1 selected").assertIsDisplayed()
    }
}
