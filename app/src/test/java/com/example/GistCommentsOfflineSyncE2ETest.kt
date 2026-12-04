package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.example.core.config.AppConfigurationImpl
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.entity.CommentSyncBadgeState
import com.example.data.local.entity.GistCommentEntity
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.model.GistCommentResponse
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.deleteGistComment
import com.example.data.repository.fetchGistComments
import com.example.data.repository.postGistComment
import com.example.data.repository.saveResponseToDb
import com.example.data.repository.updateGistComment
import com.example.data.sync.GistSyncWorker
import com.example.data.sync.GistSyncWorkerFactory
import com.example.ui.components.SyncStatusDashboardView
import com.example.ui.screens.GistDetailScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.loadComments
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GistCommentsOfflineSyncE2ETest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var database: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var offlineApi: OfflineSimulatingGitHubApiService
  private lateinit var repository: GistRepository
  private lateinit var viewModel: GistViewModel

  private val owner =
    GistOwnerResponse(login = "testUser", id = 12345, avatarUrl = "https://github.com/testUser.png")

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()

    configPrefs = ConfigPrefs(context)
    configPrefs.clear()
    configPrefs.setGithubToken("ghp_offline_comments_token")
    configPrefs.setOwnerLogin("testUser")
    configPrefs.setOwnerId(12345)
    configPrefs.setOwnerAvatarUrl("https://github.com/testUser.png")

    offlineApi = OfflineSimulatingGitHubApiService()
    repository =
      GistRepository(
        gistDao = database.gistDao(),
        apiService = offlineApi,
        configPrefs = configPrefs,
        contentEncryptor = GistContentEncryptor(context),
        syncHistoryDao = database.syncHistoryDao(),
        gistCommentDao = database.gistCommentDao(),
      )
    viewModel = GistViewModel(repository, configPrefs, AppConfigurationImpl())
  }

  @After
  fun tearDown() {
    database.close()
    configPrefs.clear()
  }

  private suspend fun seedSyncedGist(gistId: String): GistWithFiles {
    val remote =
      GistResponse(
        id = gistId,
        description = "Offline comments synced gist",
        htmlUrl = "https://gist.github.com/testUser/$gistId",
        url = "https://api.github.com/gists/$gistId",
        createdAt = "2026-09-01T10:00:00Z",
        updatedAt = "2026-09-01T10:00:00Z",
        nodeId = "node_$gistId",
        isPublic = true,
        owner = owner,
        files =
          mapOf(
            "Main.kt" to
              GistFileResponse(
                filename = "Main.kt",
                type = "text/plain",
                language = "Kotlin",
                size = 24,
                content = "fun main() = println(42)",
              ),
          ),
      )
    offlineApi.gistsList.add(remote)
    repository.saveResponseToDb(
      response = remote,
      isPinned = false,
      isLocalOnly = false,
      isDirty = false,
    )
    return requireNotNull(repository.getGist(gistId))
  }

  @Test
  fun roomCommentDao_reconcilePreservesUnsyncedMutations_andRemapsDraftGistId() = runTest {
    val dao = database.gistCommentDao()
    val gistId = "gist_reconcile_1"

    dao.insertComments(
      listOf(
        GistCommentEntity(
          id = 10L,
          gistId = gistId,
          body = "Stale remote comment",
          authorLogin = "alice",
          createdAt = "2026-09-01T10:00:00Z",
          updatedAt = "2026-09-01T10:00:00Z",
        ),
        GistCommentEntity(
          id = 20L,
          gistId = gistId,
          body = "Locally edited body",
          authorLogin = "testUser",
          createdAt = "2026-09-01T10:05:00Z",
          updatedAt = "2026-09-01T10:06:00Z",
          isDirty = true,
        ),
        GistCommentEntity(
          id = 30L,
          gistId = gistId,
          body = "Pending delete comment",
          authorLogin = "testUser",
          createdAt = "2026-09-01T10:10:00Z",
          updatedAt = "2026-09-01T10:10:00Z",
          isDeleted = true,
        ),
        GistCommentEntity(
          id = -500L,
          gistId = gistId,
          body = "Local queued reply",
          authorLogin = "testUser",
          createdAt = "2026-09-01T10:15:00Z",
          updatedAt = "2026-09-01T10:15:00Z",
          isLocalOnly = true,
        ),
      ),
    )

    // Remote has deleted #10, has outdated #20/#30, and added #40
    dao.reconcileRemoteComments(
      gistId = gistId,
      remoteComments =
        listOf(
          GistCommentEntity(
            id = 20L,
            gistId = gistId,
            body = "Old remote body",
            authorLogin = "testUser",
            createdAt = "2026-09-01T10:05:00Z",
            updatedAt = "2026-09-01T10:05:00Z",
          ),
          GistCommentEntity(
            id = 30L,
            gistId = gistId,
            body = "Pending delete comment",
            authorLogin = "testUser",
            createdAt = "2026-09-01T10:10:00Z",
            updatedAt = "2026-09-01T10:10:00Z",
          ),
          GistCommentEntity(
            id = 40L,
            gistId = gistId,
            body = "Brand new remote comment",
            authorLogin = "bob",
            createdAt = "2026-09-01T10:20:00Z",
            updatedAt = "2026-09-01T10:20:00Z",
          ),
        ),
    )

    val visible = dao.getCommentsForGist(gistId)
    assertEquals(setOf(20L, 40L, -500L), visible.map { it.id }.toSet())
    assertEquals("Locally edited body", visible.first { it.id == 20L }.body)
    assertTrue(visible.first { it.id == 20L }.isDirty)
    assertTrue(dao.getCommentById(30L)?.isDeleted == true)

    // Remap draft ID -> remote ID
    dao.remapGistId(gistId, "remote_mapped_id")
    assertTrue(dao.getCommentsForGist(gistId).isEmpty())
    assertEquals(3, dao.getCommentsForGist("remote_mapped_id").size)
  }

  @Test
  fun offlineCommentAddEditDelete_persistsInRoom_andSyncsViaGistSyncWorker() = runTest {
    val gistId = "gist_offline_sync_comments"
    seedSyncedGist(gistId)
    offlineApi.commentsMap[gistId] =
      mutableListOf(
        GistCommentResponse(
          id = 101L,
          body = "Initial remote comment 1",
          user = owner,
          createdAt = "2026-09-01T11:00:00Z",
          updatedAt = "2026-09-01T11:00:00Z",
        ),
        GistCommentResponse(
          id = 102L,
          body = "Initial remote comment 2",
          user = owner,
          createdAt = "2026-09-01T11:05:00Z",
          updatedAt = "2026-09-01T11:05:00Z",
        ),
      )

    // 1. Online fetch caches remote comments in Room
    val initialFetch = repository.fetchGistComments(gistId)
    assertTrue(initialFetch.isSuccess)
    assertEquals(2, database.gistCommentDao().getCommentsForGist(gistId).size)

    // 2. Go offline and verify cached comments remain accessible
    offlineApi.isOffline = true
    val offlineFetch = repository.fetchGistComments(gistId)
    assertTrue(offlineFetch.isSuccess)
    assertEquals(2, offlineFetch.getOrThrow().size)

    // 3. Offline mutations: add, edit, delete synced, and add+delete local-only
    val addedOffline = repository.postGistComment(gistId, "Queued offline comment").getOrThrow()
    val localId = requireNotNull(addedOffline.id)
    assertTrue("Offline comment must use a negative temporary ID", localId < 0L)

    val editedOffline =
      repository.updateGistComment(gistId, 101L, "Edited while offline").getOrThrow()
    assertEquals("Edited while offline", editedOffline.body)

    assertTrue(repository.deleteGistComment(gistId, 102L).isSuccess)

    val tempCancelled = repository.postGistComment(gistId, "Cancel me offline").getOrThrow()
    assertTrue(repository.deleteGistComment(gistId, requireNotNull(tempCancelled.id)).isSuccess)

    // Verify Room state before background sync
    val activeOffline = database.gistCommentDao().getCommentsForGist(gistId)
    assertEquals(2, activeOffline.size)
    assertTrue(activeOffline.any { it.id == localId && it.isLocalOnly })
    assertTrue(
      activeOffline.any { it.id == 101L && it.isDirty && it.body == "Edited while offline" },
    )
    val unsyncedBefore = repository.getUnsynchronizedComments()
    assertEquals(3, unsyncedBefore.size) // 1 create + 1 edit + 1 soft-delete

    // 4. Restore connectivity and execute WorkManager GistSyncWorker
    offlineApi.isOffline = false
    val worker =
      TestListenableWorkerBuilder<GistSyncWorker>(context)
        .setWorkerFactory(GistSyncWorkerFactory(repository))
        .build()
    val workResult = worker.doWork()

    assertEquals(ListenableWorker.Result.success(), workResult)
    assertTrue(repository.getUnsynchronizedComments().isEmpty())

    // Verify Room and remote API are fully converged
    val syncedRoomComments = database.gistCommentDao().getCommentsForGist(gistId)
    assertEquals(2, syncedRoomComments.size)
    assertTrue(syncedRoomComments.all { it.id > 0L && !it.isLocalOnly && !it.isDirty })
    assertTrue(syncedRoomComments.any { it.body == "Queued offline comment" })
    assertTrue(syncedRoomComments.any { it.id == 101L && it.body == "Edited while offline" })

    val remoteComments = offlineApi.commentsMap[gistId].orEmpty()
    assertEquals(2, remoteComments.size)
    assertFalse(remoteComments.any { it.id == 102L })
    assertTrue(remoteComments.any { it.body == "Queued offline comment" })
    assertTrue(remoteComments.any { it.id == 101L && it.body == "Edited while offline" })
  }

  @Test
  fun commentsOnLocalDraftGist_remapAndSyncAutomaticallyWhenDraftUploads() = runTest {
    offlineApi.isOffline = true
    val draftId =
      repository.createLocalDraft(
        description = "Offline draft with comments",
        files = listOf("Notes.md" to "# Draft notes"),
        isPublic = true,
        isPinned = false,
      )

    val localComment =
      repository.postGistComment(draftId, "Reminder attached to local draft").getOrThrow()
    assertTrue(requireNotNull(localComment.id) < 0L)
    assertEquals(1, database.gistCommentDao().getCommentsForGist(draftId).size)
    assertTrue(offlineApi.commentsMap.isEmpty())

    // Restore network and run background sync worker
    offlineApi.isOffline = false
    val worker =
      TestListenableWorkerBuilder<GistSyncWorker>(context)
        .setWorkerFactory(GistSyncWorkerFactory(repository))
        .build()
    assertEquals(ListenableWorker.Result.success(), worker.doWork())

    assertTrue(repository.getUnsynchronizedGists().isEmpty())
    assertTrue(repository.getUnsynchronizedComments().isEmpty())

    val uploadedRemoteGist = offlineApi.gistsList.firstOrNull()
    assertNotNull(uploadedRemoteGist)
    val remoteGistId = requireNotNull(uploadedRemoteGist?.id)

    val remoteComments = offlineApi.commentsMap[remoteGistId].orEmpty()
    assertEquals(1, remoteComments.size)
    assertEquals("Reminder attached to local draft", remoteComments.first().body)

    val roomCommentsForRemote = database.gistCommentDao().getCommentsForGist(remoteGistId)
    assertEquals(1, roomCommentsForRemote.size)
    assertTrue(roomCommentsForRemote.first().id > 0L)
    assertFalse(roomCommentsForRemote.first().isLocalOnly)
  }

  @Test
  fun offlineOnlyMode_queuesCommentsLocally_withoutNetworkCalls() = runTest {
    val gistId = "gist_offline_only_comments"
    seedSyncedGist(gistId)
    configPrefs.setOfflineOnly(true)
    offlineApi.isOffline = false

    val queued = repository.postGistComment(gistId, "Saved while Offline-Only").getOrThrow()
    assertTrue(requireNotNull(queued.id) < 0L)
    assertTrue(
      "Offline-Only mode must not hit remote API",
      offlineApi.commentsMap[gistId].isNullOrEmpty(),
    )
    assertEquals(1, repository.getUnsynchronizedComments().size)
  }

  @Test
  fun composeDetailScreen_offlineCommentShowsPendingBadge_andClearsAfterBackgroundSync() = runTest {
    // 1. Verify Comments tab is shown even for a local-only draft Gist
    val localDraft =
      GistWithFiles(
        gist =
          GistEntity(
            id = "draft_ui_comments",
            description = "Local draft snippet",
            htmlUrl = "",
            url = "",
            createdAt = "2026-09-01T10:00:00Z",
            updatedAt = "2026-09-01T10:00:00Z",
            nodeId = "",
            isPublic = true,
            isPinned = false,
            isLocalOnly = true,
            isDirty = false,
            ownerLogin = "testUser",
            ownerId = 12345,
            ownerAvatarUrl = "",
          ),
        files =
          listOf(
            GistFileEntity(
              fileId = "file_draft_ui",
              gistId = "draft_ui_comments",
              filename = "Draft.kt",
              type = "text/plain",
              language = "Kotlin",
              rawUrl = "",
              size = 20,
              content = "val draft = true",
            ),
          ),
      )
    database.gistDao().upsertGistWithFiles(localDraft.gist, localDraft.files)

    // 2. Seed a synced Gist and simulate offline posting through ViewModel + UI
    val syncedItem = seedSyncedGist("gist_ui_offline_badge")
    offlineApi.isOffline = true
    viewModel.setOnlineState(false)

    composeTestRule.setContent {
      MyApplicationTheme {
        GistDetailScreen(
          item = syncedItem,
          viewModel = viewModel,
          onBack = {},
          onEdit = {},
          onDelete = {},
          onTogglePin = {},
          onToggleStar = {},
        )
      }
    }

    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("detail_tab_comments"))
    composeTestRule.onNodeWithTag("detail_tab_comments").performClick()
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("gist_comments_view"))
    composeTestRule.onNodeWithTag("comments_pending_sync_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("comment_input").performTextInput("Offline UI review note")
    composeTestRule.onNodeWithTag("comment_submit_button").performClick()
    composeTestRule.waitForIdle()

    val queuedComment = viewModel.commentsList.value.firstOrNull()
    assertNotNull(queuedComment)
    val queuedId = requireNotNull(queuedComment?.id)
    assertTrue(queuedId < 0L)
    assertEquals(CommentSyncBadgeState.PENDING_UPLOAD, viewModel.commentSyncStates.value[queuedId])

    composeTestRule.onNodeWithTag("detail_screen_lazy_column").performTouchInput { swipeUp() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Offline UI review note").assertIsDisplayed()
    composeTestRule.onNodeWithTag("comment_sync_badge_$queuedId").assertIsDisplayed()

    // 3. Reconnect and run background worker -> reactive Room flow clears pending badge
    offlineApi.isOffline = false
    viewModel.setOnlineState(true)
    val worker =
      TestListenableWorkerBuilder<GistSyncWorker>(context)
        .setWorkerFactory(GistSyncWorkerFactory(repository))
        .build()
    assertEquals(ListenableWorker.Result.success(), worker.doWork())

    viewModel.loadComments(syncedItem.gist.id)
    composeTestRule.waitForIdle()

    val syncedComment = viewModel.commentsList.value.firstOrNull()
    assertNotNull(syncedComment)
    val remoteId = requireNotNull(syncedComment?.id)
    assertTrue(remoteId > 0L)
    assertEquals(CommentSyncBadgeState.SYNCED, viewModel.commentSyncStates.value[remoteId])
    composeTestRule.onNodeWithText("Offline UI review note").assertIsDisplayed()
    composeTestRule.onNodeWithTag("comment_sync_badge_$remoteId").assertDoesNotExist()
  }

  @Test
  fun composeDetailScreen_localDraftShowsCommentsTab_andHidesRevisionsTab() = runTest {
    val localDraft =
      GistWithFiles(
        gist =
          GistEntity(
            id = "draft_tab_visibility",
            description = "Local draft comments tab check",
            htmlUrl = "",
            url = "",
            createdAt = "2026-09-01T10:00:00Z",
            updatedAt = "2026-09-01T10:00:00Z",
            nodeId = "",
            isPublic = true,
            isPinned = false,
            isLocalOnly = true,
            isDirty = false,
            ownerLogin = "testUser",
            ownerId = 12345,
            ownerAvatarUrl = "",
          ),
        files =
          listOf(
            GistFileEntity(
              fileId = "file_draft_tab",
              gistId = "draft_tab_visibility",
              filename = "DraftTab.kt",
              type = "text/plain",
              language = "Kotlin",
              rawUrl = "",
              size = 20,
              content = "val ok = true",
            ),
          ),
      )
    database.gistDao().upsertGistWithFiles(localDraft.gist, localDraft.files)

    composeTestRule.setContent {
      MyApplicationTheme {
        GistDetailScreen(
          item = localDraft,
          viewModel = viewModel,
          onBack = {},
          onEdit = {},
          onDelete = {},
          onTogglePin = {},
          onToggleStar = {},
        )
      }
    }

    composeTestRule
      .onNodeWithTag("detail_screen_lazy_column")
      .performScrollToNode(hasTestTag("detail_tab_comments"))
    composeTestRule.onNodeWithTag("detail_tab_comments").assertIsDisplayed()
    composeTestRule.onNodeWithTag("detail_tab_revisions").assertDoesNotExist()
  }

  @Test
  fun syncStatusDashboard_reflectsPendingCommentsCount() {
    composeTestRule.setContent {
      MyApplicationTheme {
        SyncStatusDashboardView(
          gists = emptyList(),
          isSyncing = false,
          isOnline = true,
          onSyncClick = {},
          pendingCommentsCount = 2,
        )
      }
    }

    composeTestRule.onNodeWithTag("status_text_pending").assertIsDisplayed()
    composeTestRule.onNodeWithTag("pending_comments_sync_item").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dashboard_sync_button").assertIsEnabled()
  }
}
