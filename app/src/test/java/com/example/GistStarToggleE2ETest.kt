package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.AppConfiguration
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.interceptor.GitHubAuthInterceptor
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.fetchStarredGists
import com.example.data.repository.observeStarredGists
import com.example.data.repository.syncWithGitHub
import com.example.data.repository.toggleStarWithStatus
import com.example.di.NetworkModule
import com.example.ui.components.GistCard
import com.example.ui.components.GistDetailTopBar
import com.example.ui.components.SyncStatusDashboardView
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.toggleOfflineOnly
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.Cache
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
@Config(sdk = [36])
class GistStarToggleE2ETest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApi: FakeGitHubApiService
  private lateinit var repository: GistRepository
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
    configPrefs = ConfigPrefs(context)
    configPrefs.clear()
    configPrefs.setGithubToken("ghp_star_toggle_test_token")
    fakeApi = FakeGitHubApiService()
    repository =
      GistRepository(
        gistDao = db.gistDao(),
        apiService = fakeApi,
        configPrefs = configPrefs,
        contentEncryptor = GistContentEncryptor(context),
        syncHistoryDao = db.syncHistoryDao(),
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
    db.close()
    Dispatchers.resetMain()
  }

  private fun buildGistEntity(
    id: String,
    description: String = "Seeded gist $id",
    isStarred: Boolean = false,
    isStarredDirty: Boolean = false,
  ): GistEntity =
    GistEntity(
      id = id,
      description = description,
      htmlUrl = "https://gist.github.com/$id",
      url = "https://api.github.com/gists/$id",
      createdAt = "2026-11-30T10:00:00Z",
      updatedAt = "2026-11-30T10:00:00Z",
      nodeId = "node_$id",
      isPublic = true,
      isPinned = false,
      isLocalOnly = false,
      isDirty = false,
      isDeleted = false,
      isStarred = isStarred,
      isStarredDirty = isStarredDirty,
      ownerLogin = "testUser",
      ownerId = 12345,
      ownerAvatarUrl = "https://github.com/testUser.png",
    )

  private suspend fun seedSyncedGist(
    id: String,
    filename: String = "snippet.kt",
    content: String = "fun main() = println(\"hello\")",
    isStarred: Boolean = false,
    isStarredDirty: Boolean = false,
  ): GistWithFiles {
    val entity = buildGistEntity(id = id, isStarred = isStarred, isStarredDirty = isStarredDirty)
    val file =
      GistFileEntity(
        fileId = UUID.randomUUID().toString(),
        gistId = id,
        filename = filename,
        type = "text/plain",
        language = "Kotlin",
        rawUrl = "",
        size = content.length.toLong(),
        content = repository.encryptContent(content),
      )
    db.gistDao().upsertGistWithFiles(entity, listOf(file))
    return requireNotNull(repository.getGist(id))
  }

  private fun createLoopbackRepository(serverUrl: String): Pair<GistRepository, File> {
    val cacheDir = File(context.cacheDir, "star_loopback_${UUID.randomUUID()}")
    val httpCache = Cache(cacheDir, 2L * 1024L * 1024L)
    val okHttpClient =
      NetworkModule.provideOkHttpClient(
        authInterceptor = GitHubAuthInterceptor(configPrefs),
        context = context,
        cache = httpCache,
      )
    val retrofit =
      NetworkModule.provideRetrofit(
        okHttpClient = okHttpClient,
        moshi = NetworkModule.provideMoshi(),
        baseUrl = serverUrl,
      )
    val apiService = NetworkModule.provideGitHubApiService(retrofit)
    val repo =
      GistRepository(
        gistDao = db.gistDao(),
        apiService = apiService,
        configPrefs = configPrefs,
        contentEncryptor = GistContentEncryptor(context),
        syncHistoryDao = db.syncHistoryDao(),
        httpCache = httpCache,
      )
    return repo to cacheDir
  }

  @Test
  fun loopback_onlineStarAndUnstar_sendsPutAndDelete_updatesRoomAndPreservesFiles() = runBlocking {
    val recordedRequests = CopyOnWriteArrayList<String>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange: HttpExchange ->
      recordedRequests.add("${exchange.requestMethod} ${exchange.requestURI.path}")
      when {
        exchange.requestMethod == "PUT" && exchange.requestURI.path == "/gists/gist_http_1/star" ->
          exchange.sendResponseHeaders(204, -1)
        exchange.requestMethod == "DELETE" &&
          exchange.requestURI.path == "/gists/gist_http_1/star" ->
          exchange.sendResponseHeaders(204, -1)
        else -> exchange.sendResponseHeaders(404, -1)
      }
      exchange.close()
    }
    server.start()
    val (loopbackRepo, cacheDir) =
      createLoopbackRepository("http://127.0.0.1:${server.address.port}/")

    try {
      seedSyncedGist(id = "gist_http_1", filename = "keep_me.kt", content = "val preserved = 42")

      // 1. Star online -> PUT /gists/gist_http_1/star -> 204
      val starResult = loopbackRepo.toggleStarWithStatus("gist_http_1")
      assertTrue(starResult.isSuccess)
      val starOutcome = requireNotNull(starResult.getOrNull())
      assertTrue(starOutcome.isStarred)
      assertTrue(starOutcome.syncedToServer)
      assertFalse(starOutcome.pendingSync)

      val afterStar = requireNotNull(loopbackRepo.getGist("gist_http_1"))
      assertTrue(afterStar.gist.isStarred)
      assertFalse(afterStar.gist.isStarredDirty)
      assertEquals(1, afterStar.files.size)
      assertEquals("keep_me.kt", afterStar.files.first().filename)
      assertEquals("val preserved = 42", afterStar.files.first().content)

      val starredList = loopbackRepo.observeStarredGists().first()
      assertEquals(listOf("gist_http_1"), starredList.map { it.gist.id })

      // 2. Unstar online -> DELETE /gists/gist_http_1/star -> 204
      val unstarResult = loopbackRepo.toggleStarWithStatus("gist_http_1")
      assertTrue(unstarResult.isSuccess)
      val unstarOutcome = requireNotNull(unstarResult.getOrNull())
      assertFalse(unstarOutcome.isStarred)
      assertTrue(unstarOutcome.syncedToServer)
      assertFalse(unstarOutcome.pendingSync)

      val afterUnstar = requireNotNull(loopbackRepo.getGist("gist_http_1"))
      assertFalse(afterUnstar.gist.isStarred)
      assertFalse(afterUnstar.gist.isStarredDirty)
      assertEquals(1, afterUnstar.files.size)
      assertEquals("val preserved = 42", afterUnstar.files.first().content)

      assertEquals(
        listOf("PUT /gists/gist_http_1/star", "DELETE /gists/gist_http_1/star"),
        recordedRequests,
      )
    } finally {
      server.stop(0)
      cacheDir.deleteRecursively()
    }
  }

  @Test
  fun loopback_permanent401Error_rollsBackRoomStarStateAndPreservesFiles() = runBlocking {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange: HttpExchange ->
      val body = """{"message":"Bad credentials"}""".toByteArray()
      exchange.responseHeaders.add("Content-Type", "application/json")
      exchange.sendResponseHeaders(401, body.size.toLong())
      exchange.responseBody.use { it.write(body) }
      exchange.close()
    }
    server.start()
    val (loopbackRepo, cacheDir) =
      createLoopbackRepository("http://127.0.0.1:${server.address.port}/")

    try {
      seedSyncedGist(
        id = "gist_auth_fail",
        filename = "secret.kt",
        content = "val ok = true",
        isStarred = false,
      )

      val result = loopbackRepo.toggleStarWithStatus("gist_auth_fail")
      assertTrue(result.isFailure)

      val afterFail = requireNotNull(loopbackRepo.getGist("gist_auth_fail"))
      assertFalse(afterFail.gist.isStarred)
      assertFalse(afterFail.gist.isStarredDirty)
      assertEquals(1, afterFail.files.size)
      assertEquals("val ok = true", afterFail.files.first().content)
    } finally {
      server.stop(0)
      cacheDir.deleteRecursively()
    }
  }

  @Test
  fun offlineOnlyMode_starAndUnstar_queuesDirtyWithoutNetworkCalls_andSyncsWhenReenabled() =
    runBlocking {
      seedSyncedGist(id = "gist_off_1", filename = "offline.kt", content = "val x = 1")
      fakeApi.shouldThrowNetworkError = true
      configPrefs.setOfflineOnly(true)

      // Star while in Offline-Only mode -> zero network calls, queued in Room
      val starRes = repository.toggleStarWithStatus("gist_off_1")
      assertTrue(starRes.isSuccess)
      val starOutcome = requireNotNull(starRes.getOrNull())
      assertTrue(starOutcome.isStarred)
      assertFalse(starOutcome.syncedToServer)
      assertTrue(starOutcome.pendingSync)
      assertFalse(fakeApi.starredGistIds.contains("gist_off_1"))

      val queued = repository.getUnsynchronizedGists()
      assertEquals(listOf("gist_off_1"), queued.map { it.gist.id })
      assertEquals(1, queued.first().files.size)

      // Re-enable network & sync -> pushes star to GitHub
      configPrefs.setOfflineOnly(false)
      fakeApi.shouldThrowNetworkError = false
      val syncStar = repository.syncWithGitHub()
      assertTrue(syncStar.isSuccess)
      assertTrue(fakeApi.starredGistIds.contains("gist_off_1"))
      val syncedAfterStar = requireNotNull(repository.getGist("gist_off_1"))
      assertTrue(syncedAfterStar.gist.isStarred)
      assertFalse(syncedAfterStar.gist.isStarredDirty)
      assertEquals(1, syncedAfterStar.files.size)

      // Unstar while in Offline-Only mode -> queued locally, remote still starred until sync
      configPrefs.setOfflineOnly(true)
      val unstarRes = repository.toggleStarWithStatus("gist_off_1")
      assertTrue(unstarRes.isSuccess)
      val unstarOutcome = requireNotNull(unstarRes.getOrNull())
      assertFalse(unstarOutcome.isStarred)
      assertFalse(unstarOutcome.syncedToServer)
      assertTrue(unstarOutcome.pendingSync)
      assertTrue(fakeApi.starredGistIds.contains("gist_off_1"))

      // Sync pushes unstar to server
      configPrefs.setOfflineOnly(false)
      val syncUnstar = repository.syncWithGitHub()
      assertTrue(syncUnstar.isSuccess)
      assertFalse(fakeApi.starredGistIds.contains("gist_off_1"))
      val syncedAfterUnstar = requireNotNull(repository.getGist("gist_off_1"))
      assertFalse(syncedAfterUnstar.gist.isStarred)
      assertFalse(syncedAfterUnstar.gist.isStarredDirty)
      assertEquals(1, syncedAfterUnstar.files.size)
    }

  @Test
  fun localDraftStarredOffline_syncCreatesAndStarsOnGitHub() = runBlocking {
    val draftId =
      repository.createLocalDraft(
        description = "Offline starred draft",
        files = listOf("draft.kt" to "val draft = true"),
        isPublic = true,
        isPinned = false,
      )

    val toggleRes = repository.toggleStarWithStatus(draftId)
    assertTrue(toggleRes.isSuccess)
    val outcome = requireNotNull(toggleRes.getOrNull())
    assertTrue(outcome.isStarred)
    assertFalse(outcome.syncedToServer)
    assertFalse(outcome.pendingSync)

    val syncRes = repository.syncWithGitHub()
    assertTrue(syncRes.isSuccess)

    val allSynced = db.gistDao().getSyncedGists()
    assertEquals(1, allSynced.size)
    val remoteGist = allSynced.first()
    assertTrue(remoteGist.gist.isStarred)
    assertFalse(remoteGist.gist.isStarredDirty)
    assertTrue(fakeApi.starredGistIds.contains(remoteGist.gist.id))
  }

  @Test
  fun fetchStarredGists_reconcilesRemoteUnstarsWhilePreservingDirtyLocalToggle() = runBlocking {
    seedSyncedGist(
      id = "g_clean_unstar",
      filename = "old_star.kt",
      isStarred = true,
      isStarredDirty = false,
    )
    seedSyncedGist(
      id = "g_dirty_local",
      filename = "dirty_star.kt",
      isStarred = true,
      isStarredDirty = true,
    )

    fakeApi.gistsList.add(
      GistResponse(
        id = "g_remote_star",
        description = "Starred remotely",
        isPublic = true,
        files =
          mapOf(
            "remote.kt" to
              GistFileResponse("remote.kt", "text/plain", "Kotlin", "", 10, "val r = 1"),
          ),
        createdAt = "2026-11-30T11:00:00Z",
        updatedAt = "2026-11-30T11:00:00Z",
      ),
    )
    fakeApi.starredGistIds.add("g_remote_star")

    val fetchRes = repository.fetchStarredGists()
    assertTrue(fetchRes.isSuccess)

    val remoteStarred = requireNotNull(repository.getGist("g_remote_star"))
    assertTrue(remoteStarred.gist.isStarred)
    assertFalse(remoteStarred.gist.isStarredDirty)

    val cleaned = requireNotNull(repository.getGist("g_clean_unstar"))
    assertFalse(cleaned.gist.isStarred)
    assertFalse(cleaned.gist.isStarredDirty)
    assertEquals(1, cleaned.files.size)

    val dirtyLocal = requireNotNull(repository.getGist("g_dirty_local"))
    assertTrue(dirtyLocal.gist.isStarred)
    assertTrue(dirtyLocal.gist.isStarredDirty)
  }

  @Test
  fun viewModel_toggleStarOnlineAndOffline_emitsClearStatusFeedback() = runTest {
    seedSyncedGist(id = "vm_gist_1", filename = "vm.kt", content = "val vm = 1")
    advanceUntilIdle()

    // Online star
    viewModel.toggleStar("vm_gist_1")
    advanceUntilIdle()
    assertEquals("Starred on GitHub", viewModel.statusMessage.value)
    assertTrue(fakeApi.starredGistIds.contains("vm_gist_1"))

    // Online unstar
    viewModel.toggleStar("vm_gist_1")
    advanceUntilIdle()
    assertEquals("Removed star on GitHub", viewModel.statusMessage.value)
    assertFalse(fakeApi.starredGistIds.contains("vm_gist_1"))

    // Offline-Only star
    viewModel.toggleOfflineOnly()
    advanceUntilIdle()
    viewModel.toggleStar("vm_gist_1")
    advanceUntilIdle()
    assertEquals("Starred offline — queued for sync", viewModel.statusMessage.value)
    assertFalse(fakeApi.starredGistIds.contains("vm_gist_1"))
    assertNotNull(
      repository.getGist("vm_gist_1")?.gist?.takeIf { it.isStarred && it.isStarredDirty },
    )
  }

  @Test
  fun composeUi_gistCardAndDetailTopBar_reflectStarAndUnstarPendingStates() {
    var gistState by
      mutableStateOf(
        GistWithFiles(
          gist = buildGistEntity(id = "ui_star_1", description = "Star UI test"),
          files =
            listOf(
              GistFileEntity(
                fileId = "f1",
                gistId = "ui_star_1",
                filename = "StarDemo.kt",
                type = "text/plain",
                language = "Kotlin",
                rawUrl = "",
                size = 12,
                content = "val star = 1",
              ),
            ),
        ),
      )

    composeTestRule.setContent {
      MyApplicationTheme {
        Column {
          GistDetailTopBar(
            item = gistState,
            showBackArrow = false,
            onBack = {},
            hasViewModel = false,
            activeDetailTab = "files",
            onToggleRevisions = {},
            onFork = null,
            isForking = false,
            onToggleStar = {
              val next = !gistState.gist.isStarred
              gistState =
                gistState.copy(gist = gistState.gist.copy(isStarred = next, isStarredDirty = true))
            },
            onTogglePin = {},
          )
          GistCard(
            item = gistState,
            onTogglePin = {},
            onToggleStar = {
              val next = !gistState.gist.isStarred
              gistState =
                gistState.copy(gist = gistState.gist.copy(isStarred = next, isStarredDirty = true))
            },
            onEdit = {},
            onDelete = {},
            onPreview = {},
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("star_button_ui_star_1").assertIsDisplayed().performClick()

    composeTestRule
      .onNodeWithTag("star_pending_badge_ui_star_1", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("Star Pending", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule
      .onAllNodes(
        androidx.compose.ui.test.hasContentDescription("Unstar gist"),
        useUnmergedTree = true,
      )
      .fetchSemanticsNodes()
      .also { assertTrue(it.isNotEmpty()) }

    composeTestRule.onNodeWithTag("detail_star_button").assertIsDisplayed().performClick()
    composeTestRule
      .onNodeWithTag("unstar_pending_badge_ui_star_1", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("Unstar Pending", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule
      .onNodeWithContentDescription("Unstar Pending", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule
      .onAllNodes(
        androidx.compose.ui.test.hasContentDescription("Star gist"),
        useUnmergedTree = true,
      )
      .fetchSemanticsNodes()
      .also { assertTrue(it.isNotEmpty()) }
  }

  @Test
  fun composeUi_syncDashboard_surfacesPendingStarAndUnstarAndEnablesSyncButton() {
    val unstarPendingGist =
      GistWithFiles(
        gist =
          buildGistEntity(
            id = "dash_star_1",
            description = "Queued unstar change",
            isStarred = false,
            isStarredDirty = true,
          ),
        files =
          listOf(
            GistFileEntity(
              fileId = "f2",
              gistId = "dash_star_1",
              filename = "queued.kt",
              type = "text/plain",
              language = "Kotlin",
              rawUrl = "",
              size = 8,
              content = "val q = 1",
            ),
          ),
      )

    var syncClicked = false
    composeTestRule.setContent {
      MyApplicationTheme {
        SyncStatusDashboardView(
          gists = listOf(unstarPendingGist),
          isSyncing = false,
          isOnline = true,
          onSyncClick = { syncClicked = true },
        )
      }
    }

    composeTestRule.onNodeWithText("Unstar Pending").assertIsDisplayed()
    composeTestRule.onNodeWithTag("locally_modified_gist_item_dash_star_1").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("dashboard_sync_button")
      .assertIsDisplayed()
      .assertIsEnabled()
      .performClick()
    assertTrue(syncClicked)
  }
}
