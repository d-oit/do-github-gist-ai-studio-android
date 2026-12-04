package com.example

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.dao.GistDao
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.ConflictGistData
import com.example.data.repository.ConflictResolutionStrategy
import com.example.data.repository.GistRepository
import com.example.data.repository.resolveConflict
import com.example.ui.components.ConflictResolutionDialog
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.dismissConflict
import com.example.ui.viewmodel.resolveConflict
import com.example.ui.viewmodel.triggerConflict
import java.util.UUID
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
class ConflictResolutionTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var gistDao: GistDao
  private lateinit var fakeApi: FakeGitHubApiService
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
    configPrefs.setGithubToken("valid_test_token")

    fakeApi = FakeGitHubApiService()
    repository = GistRepository(gistDao, fakeApi, configPrefs)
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
    Dispatchers.resetMain()
    db.close()
  }

  private suspend fun createSampleConflict(gistId: String = "gist_conflict_123"): ConflictGistData {
    val localGist =
      GistEntity(
        id = gistId,
        description = "Local edits description",
        htmlUrl = "https://gist.github.com/testUser/$gistId",
        url = "https://api.github.com/gists/$gistId",
        createdAt = "2026-07-09T09:00:00Z",
        updatedAt = "2026-07-09T10:00:00Z",
        nodeId = "node_123",
        isPublic = true,
        isPinned = false,
        isLocalOnly = false,
        isDirty = true,
        ownerLogin = "testUser",
        ownerId = 12345,
        ownerAvatarUrl = "",
      )
    val localFile =
      GistFileEntity(
        fileId = UUID.randomUUID().toString(),
        gistId = gistId,
        filename = "main.kt",
        type = "text/plain",
        language = "Kotlin",
        rawUrl = "",
        size = 25L,
        content = "fun main() { println(\"local\") }",
      )
    val localGistWithFiles = GistWithFiles(localGist, listOf(localFile))
    gistDao.upsertGistWithFiles(localGist, listOf(localFile))

    val remoteGist =
      GistResponse(
        id = gistId,
        description = "Remote GitHub description",
        htmlUrl = "https://gist.github.com/testUser/$gistId",
        url = "https://api.github.com/gists/$gistId",
        createdAt = "2026-07-09T09:00:00Z",
        updatedAt = "2026-07-09T11:00:00Z",
        nodeId = "node_123",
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
                size = 26L,
                content = "fun main() { println(\"remote\") }",
              ),
          ),
      )
    fakeApi.gistsList.add(remoteGist)

    return ConflictGistData(
      localGist = localGistWithFiles,
      remoteGist = remoteGist,
      reason = "Remote Gist was modified on GitHub while local changes were pending.",
    )
  }

  @Test
  fun test_resolveConflict_keepLocal_updatesRemoteAndClearsDirtyFlag() =
    runTest(testDispatcher) {
      val conflict = createSampleConflict()
      repository.setActiveConflict(conflict)

      val result = repository.resolveConflict(conflict, ConflictResolutionStrategy.KEEP_LOCAL)
      assertTrue(result.isSuccess)

      // Verify local DB state
      val localGistInDb = gistDao.getGistById("gist_conflict_123")
      assertNotNull(localGistInDb)
      assertFalse("isDirty should be cleared", localGistInDb!!.gist.isDirty)
      assertFalse("isLocalOnly should remain false", localGistInDb.gist.isLocalOnly)
      assertEquals("Local edits description", localGistInDb.gist.description)
      assertEquals("fun main() { println(\"local\") }", localGistInDb.files.first().content)

      // Verify active conflict cleared
      assertNull(repository.activeConflict.value)

      // Verify remote GitHub mock state updated with local content
      val remoteGistInApi = fakeApi.getGist("gist_conflict_123")
      assertEquals("Local edits description", remoteGistInApi.description)
      assertEquals(
        "fun main() { println(\"local\") }",
        remoteGistInApi.files?.get("main.kt")?.content,
      )
    }

  @Test
  fun test_resolveConflict_keepLocal_emitsNullForRemovedAndRenamedFiles() =
    runTest(testDispatcher) {
      val baseConflict = createSampleConflict(gistId = "gist_conflict_rename")
      val localWithSyncedNames =
        baseConflict.localGist.copy(
          gist =
            baseConflict.localGist.gist.copy(syncedFilenames = listOf("main.kt", "obsolete.kt")),
        )
      val remoteWithExtraFile =
        baseConflict.remoteGist.copy(
          files =
            baseConflict.remoteGist.files.orEmpty() +
              ("remote_only.kt" to
                GistFileResponse(
                  filename = "remote_only.kt",
                  type = "text/plain",
                  language = "Kotlin",
                  rawUrl = "",
                  size = 10L,
                  content = "val r = 1",
                )),
        )
      val conflict =
        ConflictGistData(
          localGist = localWithSyncedNames,
          remoteGist = remoteWithExtraFile,
          reason = "Remote edits conflict with local file removal",
        )

      val result = repository.resolveConflict(conflict, ConflictResolutionStrategy.KEEP_LOCAL)
      assertTrue(result.isSuccess)
      val patch = fakeApi.lastUpdateRequest
      assertNotNull(patch)
      assertTrue(patch!!.files.containsKey("obsolete.kt"))
      assertNull(patch.files["obsolete.kt"])
      assertTrue(patch.files.containsKey("remote_only.kt"))
      assertNull(patch.files["remote_only.kt"])
    }

  @Test
  fun test_resolveConflict_acceptRemote_overwritesLocalWithRemote() =
    runTest(testDispatcher) {
      val conflict = createSampleConflict()
      repository.setActiveConflict(conflict)

      val result = repository.resolveConflict(conflict, ConflictResolutionStrategy.ACCEPT_REMOTE)
      assertTrue(result.isSuccess)

      // Verify local DB state updated with remote content
      val localGistInDb = gistDao.getGistById("gist_conflict_123")
      assertNotNull(localGistInDb)
      assertFalse("isDirty should be cleared", localGistInDb!!.gist.isDirty)
      assertEquals("Remote GitHub description", localGistInDb.gist.description)
      assertEquals("fun main() { println(\"remote\") }", localGistInDb.files.first().content)

      // Verify active conflict cleared
      assertNull(repository.activeConflict.value)
    }

  @Test
  fun test_resolveConflict_saveAsCopy_createsNewLocalDraftAndAcceptsRemote() =
    runTest(testDispatcher) {
      val conflict = createSampleConflict()
      repository.setActiveConflict(conflict)

      val result = repository.resolveConflict(conflict, ConflictResolutionStrategy.SAVE_AS_COPY)
      assertTrue(result.isSuccess)

      // Verify original gist now contains remote content and is not dirty
      val originalGist = gistDao.getGistById("gist_conflict_123")
      assertNotNull(originalGist)
      assertFalse(originalGist!!.gist.isDirty)
      assertEquals("Remote GitHub description", originalGist.gist.description)
      assertEquals("fun main() { println(\"remote\") }", originalGist.files.first().content)

      // Verify a new local-only copy draft was created with local edits
      val allGists = gistDao.observeAllGists().first()
      assertEquals("Should now have 2 gists in database", 2, allGists.size)

      val localCopy = allGists.find { it.gist.id != "gist_conflict_123" }
      assertNotNull("Local copy draft should exist", localCopy)
      assertTrue("Should be flagged as local-only draft", localCopy!!.gist.isLocalOnly)
      assertTrue(
        "Description should include [Local Copy]",
        localCopy.gist.description?.startsWith("[Local Copy]") == true,
      )
      assertEquals("fun main() { println(\"local\") }", localCopy.files.first().content)

      // Verify active conflict cleared
      assertNull(repository.activeConflict.value)
    }

  @Test
  fun test_viewModelConflictExtensions_triggerAndDismissConflict() =
    runTest(testDispatcher) {
      val conflict = createSampleConflict()

      viewModel.triggerConflict(conflict)
      assertEquals(conflict, viewModel.activeConflict.value)

      viewModel.dismissConflict()
      assertNull(viewModel.activeConflict.value)
    }

  @Test
  fun test_conflictResolutionDialog_rendersDiffAndTriggersAction() =
    runTest(testDispatcher) {
      val conflict = createSampleConflict()
      var resolvedStrategy: ConflictResolutionStrategy? = null
      var dismissed = false

      composeTestRule.setContent {
        MyApplicationTheme {
          ConflictResolutionDialog(
            conflict = conflict,
            isResolving = false,
            onResolve = { resolvedStrategy = it },
            onDismiss = { dismissed = true },
          )
        }
      }

      // Verify dialog elements exist
      composeTestRule.onNodeWithTag("conflict_resolution_dialog").assertIsDisplayed()
      composeTestRule.onNodeWithTag("conflict_diff_container").assertIsDisplayed()

      // Verify mode toggle buttons
      composeTestRule.onNodeWithTag("btn_conflict_mode_unified").assertIsDisplayed()
      composeTestRule.onNodeWithTag("btn_conflict_mode_split").assertIsDisplayed()
      composeTestRule.onNodeWithTag("btn_conflict_mode_split").performClick()

      // Verify action buttons
      composeTestRule.onNodeWithTag("btn_conflict_keep_local").assertExists()
      composeTestRule.onNodeWithTag("btn_conflict_accept_remote").assertExists()
      composeTestRule.onNodeWithTag("btn_conflict_save_copy").assertExists()
      composeTestRule.onNodeWithTag("btn_conflict_dismiss").assertExists()

      // Click "Keep Local"
      composeTestRule.onNodeWithTag("btn_conflict_keep_local").performScrollTo().performClick()
      assertEquals(ConflictResolutionStrategy.KEEP_LOCAL, resolvedStrategy)

      // Click "Dismiss"
      composeTestRule.onNodeWithTag("btn_conflict_dismiss").performScrollTo().performClick()
      assertTrue(dismissed)
    }
}
