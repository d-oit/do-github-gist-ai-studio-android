package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.AppConfigurationImpl
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.api.GitHubApiService
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistHistoryChangeStatus
import com.example.data.remote.model.GistHistoryResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.GistRevisionSnapshotCache
import com.example.data.repository.fetchGistCommitsPage
import com.example.data.repository.fetchGistRevisionCached
import com.example.ui.components.FileChangeStatus
import com.example.ui.components.GistPreviewDialog
import com.example.ui.components.buildRevisionFileDiffs
import com.example.ui.screens.GistDetailScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.loadGistHistory
import com.example.ui.viewmodel.loadMoreGistHistory
import com.example.ui.viewmodel.selectBaseRevision
import com.example.ui.viewmodel.selectRevision
import com.example.ui.viewmodel.stepToAdjacentRevision
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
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
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GistRevisionHistoryE2ETest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApi: FakeGitHubApiService
  private lateinit var repository: GistRepository
  private lateinit var viewModel: GistViewModel

  private val owner =
    GistOwnerResponse(login = "octocat", id = 42, avatarUrl = "https://github.com/octocat.png")

  private val shaV3 = "3333333aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
  private val shaV2 = "2222222bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
  private val shaV1 = "1111111ccccccccccccccccccccccccccccccccc"
  private val gistId = "gist_rev_history_001"

  @Before
  fun setUp() {
    GistRevisionSnapshotCache.clear()
    context = ApplicationProvider.getApplicationContext()
    database =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

    configPrefs = ConfigPrefs(context)
    configPrefs.clear()
    configPrefs.setGithubToken("ghp_revision_history_token")
    configPrefs.setOwnerLogin("octocat")
    configPrefs.setOwnerId(42)

    fakeApi = FakeGitHubApiService()
    seedSampleGistWithRevisions()

    repository =
      GistRepository(
        gistDao = database.gistDao(),
        apiService = fakeApi,
        configPrefs = configPrefs,
        gistCommentDao = database.gistCommentDao(),
      )
    viewModel = GistViewModel(repository, configPrefs, AppConfigurationImpl())
  }

  @After
  fun tearDown() {
    GistRevisionSnapshotCache.clear()
    database.close()
    configPrefs.clear()
  }

  private fun seedSampleGistWithRevisions() {
    val commits =
      mutableListOf(
        GistHistoryResponse(
          url = "https://api.github.com/gists/$gistId/$shaV3",
          version = shaV3,
          user = owner,
          changeStatus = GistHistoryChangeStatus(deletions = 1, additions = 3, total = 4),
          committedAt = "2026-10-03T15:30:00Z",
        ),
        GistHistoryResponse(
          url = "https://api.github.com/gists/$gistId/$shaV2",
          version = shaV2,
          user = owner,
          changeStatus = GistHistoryChangeStatus(deletions = 1, additions = 2, total = 3),
          committedAt = "2026-10-02T12:00:00Z",
        ),
        GistHistoryResponse(
          url = "https://api.github.com/gists/$gistId/$shaV1",
          version = shaV1,
          user = owner,
          changeStatus = GistHistoryChangeStatus(deletions = 0, additions = 2, total = 2),
          committedAt = "2026-10-01T09:00:00Z",
        ),
      )

    fakeApi.commitsMap[gistId] = commits
    fakeApi.emitCommitsLinkHeaders = true

    val snapshotV1 =
      GistResponse(
        id = gistId,
        description = "Revision demo gist",
        owner = owner,
        files =
          mapOf(
            "Main.kt" to
              GistFileResponse(
                filename = "Main.kt",
                content = "fun main() {\n  println(\"v1\")\n}",
              ),
            "Legacy.txt" to GistFileResponse(filename = "Legacy.txt", content = "old notes"),
          ),
      )
    val snapshotV2 =
      GistResponse(
        id = gistId,
        description = "Revision demo gist",
        owner = owner,
        files =
          mapOf(
            "Main.kt" to
              GistFileResponse(
                filename = "Main.kt",
                content = "fun main() {\n  println(\"v2\")\n  println(\"second\")\n}",
              ),
            "Legacy.txt" to GistFileResponse(filename = "Legacy.txt", content = "old notes"),
          ),
      )
    val snapshotV3 =
      GistResponse(
        id = gistId,
        description = "Revision demo gist",
        owner = owner,
        files =
          mapOf(
            "Main.kt" to
              GistFileResponse(
                filename = "Main.kt",
                content = "fun main() {\n  println(\"v3\")\n  println(\"second\")\n}",
              ),
            "README.md" to
              GistFileResponse(filename = "README.md", content = "# Docs\nAdded in v3"),
          ),
      )

    fakeApi.gistsList.add(snapshotV3.copy(history = commits))
    fakeApi.revisionsMap[gistId to shaV1] = snapshotV1
    fakeApi.revisionsMap[gistId to shaV2] = snapshotV2
    fakeApi.revisionsMap[gistId to shaV3] = snapshotV3
  }

  private fun sampleLocalGistWithFiles(): GistWithFiles {
    return GistWithFiles(
      gist =
        GistEntity(
          id = gistId,
          description = "Revision demo gist",
          htmlUrl = "https://gist.github.com/octocat/$gistId",
          url = "https://api.github.com/gists/$gistId",
          createdAt = "2026-10-01T09:00:00Z",
          updatedAt = "2026-10-03T15:30:00Z",
          nodeId = "node_rev",
          isPublic = true,
          isPinned = false,
          isLocalOnly = false,
          isDirty = false,
          ownerLogin = "octocat",
          ownerId = 42,
          ownerAvatarUrl = "https://github.com/octocat.png",
        ),
      files =
        listOf(
          GistFileEntity(
            fileId = "f1",
            gistId = gistId,
            filename = "Main.kt",
            type = "text/plain",
            language = "Kotlin",
            rawUrl = "",
            size = 50L,
            content = "fun main() {\n  println(\"v3\")\n}",
          ),
        ),
    )
  }

  // ---- Tier 1: DiffUtils file classification & exact line counts ----

  @Test
  fun test_buildRevisionFileDiffs_classifiesAddedModifiedRemovedAndUnchanged() {
    val base =
      GistResponse(
        id = gistId,
        files =
          mapOf(
            "Main.kt" to GistFileResponse(filename = "Main.kt", content = "line1\nline2"),
            "Same.kt" to GistFileResponse(filename = "Same.kt", content = "const val A = 1"),
            "Removed.txt" to GistFileResponse(filename = "Removed.txt", content = "bye\nworld"),
          ),
      )
    val target =
      GistResponse(
        id = gistId,
        files =
          mapOf(
            "Main.kt" to GistFileResponse(filename = "Main.kt", content = "line1\nline2_updated"),
            "Same.kt" to GistFileResponse(filename = "Same.kt", content = "const val A = 1"),
            "Added.md" to GistFileResponse(filename = "Added.md", content = "# Title\nBody"),
          ),
      )

    val diffs =
      buildRevisionFileDiffs(baseGist = base, targetGist = target).associateBy { it.filename }

    assertEquals(FileChangeStatus.ADDED, diffs.getValue("Added.md").status)
    assertEquals(2, diffs.getValue("Added.md").additions)
    assertEquals(0, diffs.getValue("Added.md").deletions)

    assertEquals(FileChangeStatus.MODIFIED, diffs.getValue("Main.kt").status)
    assertEquals(1, diffs.getValue("Main.kt").additions)
    assertEquals(1, diffs.getValue("Main.kt").deletions)

    assertEquals(FileChangeStatus.REMOVED, diffs.getValue("Removed.txt").status)
    assertEquals(0, diffs.getValue("Removed.txt").additions)
    assertEquals(2, diffs.getValue("Removed.txt").deletions)

    assertEquals(FileChangeStatus.UNCHANGED, diffs.getValue("Same.kt").status)
    assertEquals(0, diffs.getValue("Same.kt").additions)
    assertEquals(0, diffs.getValue("Same.kt").deletions)
  }

  // ---- Tier 2: Real HTTP Loopback Retrofit Integration + Snapshot Caching ----

  @Test
  fun test_retrofitHttpLoopback_fetchesPaginatedCommitsAndCachesSnapshots() = runTest {
    val snapshotHits = AtomicInteger(0)
    val server = ServerSocket(0)
    val port = server.localPort
    val executor = Executors.newSingleThreadExecutor()

    val serverFuture = executor.submit {
      repeat(3) {
        server.accept().use { socket ->
          val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
          val requestLine = reader.readLine() ?: return@use
          while (true) {
            val line = reader.readLine()
            if (line.isNullOrEmpty()) break
          }
          val (headers, body) =
            when {
              requestLine.contains("/gists/$gistId/commits?page=1&per_page=2") -> {
                val link =
                  "<http://127.0.0.1:$port/gists/$gistId/commits?page=2&per_page=2>; rel=\"next\""
                "Link: $link\r\n" to
                  """[{"version":"$shaV3","committed_at":"2026-10-03T15:30:00Z","change_status":{"additions":3,"deletions":1,"total":4}},{"version":"$shaV2","committed_at":"2026-10-02T12:00:00Z","change_status":{"additions":2,"deletions":1,"total":3}}]"""
              }
              requestLine.contains("/gists/$gistId/commits?page=2&per_page=2") -> {
                "" to
                  """[{"version":"$shaV1","committed_at":"2026-10-01T09:00:00Z","change_status":{"additions":2,"deletions":0,"total":2}}]"""
              }
              requestLine.contains("/gists/$gistId/$shaV3") -> {
                snapshotHits.incrementAndGet()
                "" to
                  """{"id":"$gistId","files":{"Main.kt":{"filename":"Main.kt","content":"println(\"v3\")"}}}"""
              }
              else -> "" to "[]"
            }
          val response =
            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n${headers}Content-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
          socket.getOutputStream().write(response.toByteArray())
          socket.getOutputStream().flush()
        }
      }
    }

    try {
      val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
      val retrofitApi =
        Retrofit.Builder()
          .baseUrl("http://127.0.0.1:$port/")
          .client(OkHttpClient())
          .addConverterFactory(MoshiConverterFactory.create(moshi))
          .build()
          .create(GitHubApiService::class.java)

      val httpRepo = GistRepository(database.gistDao(), retrofitApi, configPrefs)

      val page1 = httpRepo.fetchGistCommitsPage(gistId, page = 1, perPage = 2).getOrThrow()
      assertEquals(2, page1.commits.size)
      assertTrue(page1.hasMore)

      val page2 = httpRepo.fetchGistCommitsPage(gistId, page = 2, perPage = 2).getOrThrow()
      assertEquals(1, page2.commits.size)
      assertFalse(page2.hasMore)
      assertEquals(shaV1, page2.commits.first().version)

      val firstFetch = httpRepo.fetchGistRevisionCached(gistId, shaV3).getOrThrow()
      val secondFetch = httpRepo.fetchGistRevisionCached(gistId, shaV3).getOrThrow()
      assertEquals(
        firstFetch.files?.get("Main.kt")?.content,
        secondFetch.files?.get("Main.kt")?.content,
      )
      assertEquals(1, snapshotHits.get())
    } finally {
      serverFuture.get()
      server.close()
      executor.shutdownNow()
    }
  }

  // ---- Tier 3: ViewModel Lifecycle, Pagination, Arbitrary Compare, Stepping & Retry ----

  @Test
  fun test_viewModel_paginationArbitraryCompareSteppingAndCache() {
    viewModel.loadGistHistory(gistId, perPage = 2)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingHistory.value && viewModel.historyList.value != null
    }
    assertEquals(2, viewModel.historyList.value?.size)
    assertTrue(viewModel.hasMoreHistoryPages.value)

    viewModel.loadMoreGistHistory(gistId, perPage = 2)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingMoreHistory.value && viewModel.historyList.value?.size == 3
    }
    assertEquals(listOf(shaV3, shaV2, shaV1), viewModel.historyList.value?.map { it.version })
    assertFalse(viewModel.hasMoreHistoryPages.value)

    // Select latest commit (v3) -> defaults to parent (v2)
    viewModel.selectRevision(gistId, shaV3)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingRevisionContent.value && viewModel.currentRevisionGist.value != null
    }
    assertEquals(shaV3, viewModel.selectedRevisionSha.value)
    assertEquals(shaV2, viewModel.compareBaseRevisionSha.value)
    assertNotNull(viewModel.parentRevisionGist.value)

    // Switch base commit arbitrarily to initial commit (v1)
    viewModel.selectBaseRevision(gistId, shaV1)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingRevisionContent.value && viewModel.compareBaseRevisionSha.value == shaV1
    }
    val diffsV3VsV1 =
      buildRevisionFileDiffs(
          viewModel.parentRevisionGist.value,
          viewModel.currentRevisionGist.value,
        )
        .associateBy { it.filename }
    assertEquals(FileChangeStatus.ADDED, diffsV3VsV1.getValue("README.md").status)
    assertEquals(FileChangeStatus.REMOVED, diffsV3VsV1.getValue("Legacy.txt").status)
    assertEquals(FileChangeStatus.MODIFIED, diffsV3VsV1.getValue("Main.kt").status)
    // Snapshot v3 was cached, so fakeApi fetched v3 only once!
    assertEquals(1, fakeApi.revisionFetchCounts[gistId to shaV3])

    // Step to older commit (v2) -> base automatically becomes v1
    viewModel.stepToAdjacentRevision(gistId, older = true)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingRevisionContent.value && viewModel.selectedRevisionSha.value == shaV2
    }
    assertEquals(shaV1, viewModel.compareBaseRevisionSha.value)

    // Step back to newer commit (v3)
    viewModel.stepToAdjacentRevision(gistId, older = false)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingRevisionContent.value && viewModel.selectedRevisionSha.value == shaV3
    }
    assertEquals(shaV2, viewModel.compareBaseRevisionSha.value)
  }

  @Test
  fun test_viewModel_errorAndRetryRecovery() {
    fakeApi.shouldThrowNetworkError = true
    viewModel.loadGistHistory(gistId)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingHistory.value && viewModel.historyError.value != null
    }
    assertNotNull(viewModel.historyError.value)

    fakeApi.shouldThrowNetworkError = false
    viewModel.loadGistHistory(gistId)
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      !viewModel.isLoadingHistory.value && viewModel.historyList.value?.size == 3
    }
    assertNull(viewModel.historyError.value)
  }

  // ---- Tier 4: Robolectric Compose UI E2E (Detail Screen & Preview Dialog) ----

  @Test
  fun test_gistDetailScreen_revisionsTab_noNestedScrollCrashAndFullCommitComparisonFlow() {
    val gistItem = sampleLocalGistWithFiles()

    composeTestRule.setContent {
      MyApplicationTheme {
        GistDetailScreen(
          item = gistItem,
          viewModel = viewModel,
          onBack = {},
          onEdit = {},
          onDelete = {},
          onTogglePin = {},
          onToggleStar = {},
        )
      }
    }

    // Scroll to and click the Revisions tab inside GistDetailScreen's LazyColumn
    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("detail_tab_revisions"))
    composeTestRule.onNodeWithTag("detail_tab_revisions").performClick()
    composeTestRule.waitForIdle()

    // Wait for commits to finish loading, then scroll to the revision card inside
    // detail_screen_lazy_column
    composeTestRule.waitUntil(timeoutMillis = 4000) {
      !viewModel.isLoadingHistory.value && viewModel.historyList.value != null
    }
    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("revision_item_$shaV3"))
    composeTestRule.onNodeWithTag("revision_item_$shaV3").assertIsDisplayed().performClick()

    // Verify diff view renders with file cards, status badges, Unified/Split toggle, and stepper
    composeTestRule.waitUntil(timeoutMillis = 4000) {
      !viewModel.isLoadingRevisionContent.value && viewModel.currentRevisionGist.value != null
    }
    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("revision_file_card_README.md"))
    composeTestRule.onNodeWithText("README.md").performScrollTo().assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("diff_mode_split")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    composeTestRule
      .onNodeWithTag("diff_mode_unified")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()

    // Compare arbitrarily against initial commit via the base selector dropdown
    composeTestRule
      .onNodeWithTag("revision_compare_base_selector")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    composeTestRule.onNodeWithTag("revision_base_option_$shaV1").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      viewModel.compareBaseRevisionSha.value == shaV1 && !viewModel.isLoadingRevisionContent.value
    }

    // Step to older commit using the commit stepper button
    composeTestRule
      .onNodeWithTag("revision_prev_button")
      .performScrollTo()
      .assertIsEnabled()
      .performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) {
      viewModel.selectedRevisionSha.value == shaV2 && !viewModel.isLoadingRevisionContent.value
    }

    // Return to timeline list
    composeTestRule
      .onNodeWithTag("revision_back_button")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    composeTestRule.waitUntil(timeoutMillis = 3000) { viewModel.selectedRevisionSha.value == null }
    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("revision_history_list"))
    composeTestRule.onNodeWithTag("revision_history_list").assertIsDisplayed()
  }

  @Test
  fun test_gistPreviewDialog_revisionsTab_displaysTimelineAndDiff() {
    val gistItem = sampleLocalGistWithFiles()

    composeTestRule.setContent {
      MyApplicationTheme {
        GistPreviewDialog(show = true, item = gistItem, viewModel = viewModel, onDismiss = {})
      }
    }

    composeTestRule.onNodeWithTag("preview_tab_revisions").assertIsDisplayed().performClick()
    composeTestRule.waitUntil(timeoutMillis = 4000) {
      composeTestRule.onAllNodesWithText(shaV3.take(7)).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("revision_item_$shaV3").assertIsDisplayed().performClick()

    composeTestRule.waitUntil(timeoutMillis = 4000) {
      !viewModel.isLoadingRevisionContent.value && viewModel.currentRevisionGist.value != null
    }
    composeTestRule
      .onNodeWithTag("revision_diff_list")
      .performScrollToNode(hasTestTag("revision_file_card_Main.kt"))
    composeTestRule.onNodeWithTag("revision_file_card_Main.kt").assertIsDisplayed()
    composeTestRule.onNodeWithText("Modified").assertIsDisplayed()
  }
}
