package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.AppConfiguration
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.api.GitHubLinkHeaderParser
import com.example.data.remote.api.GitHubPagination
import com.example.data.remote.interceptor.GitHubAuthInterceptor
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.fetchFromRemoteConditional
import com.example.di.NetworkModule
import com.example.ui.components.ConfigPaginationCard
import com.example.ui.components.GistListView
import com.example.ui.components.GitHubGistApiList
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.ExplorerMode
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.loadMoreGists
import com.example.ui.viewmodel.loadMoreRemoteGists
import com.example.ui.viewmodel.refreshGists
import com.example.ui.viewmodel.setExplorerMode
import com.example.ui.viewmodel.updateGistsPerPage
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class GistNetworkPaginationE2ETest {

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
    configPrefs.setGithubToken("ghp_pagination_test_token")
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
    configPrefs.clear()
    Dispatchers.resetMain()
  }

  @Test
  fun linkHeaderParser_extractsRelationsAndDetectsExactMultipleLastPage() {
    val firstPageHeader =
      "<https://api.github.com/gists?page=2&per_page=10>; rel=\"next\", " +
        "<https://api.github.com/gists?page=4&per_page=10>; rel=\"last\""
    val firstParsed = GitHubLinkHeaderParser.parse(firstPageHeader)
    assertEquals(2, firstParsed.nextPage)
    assertEquals(4, firstParsed.lastPage)
    assertNull(firstParsed.prevPage)
    assertTrue(firstParsed.hasNextPage)
    assertTrue(GitHubLinkHeaderParser.resolveHasMorePages(firstPageHeader, 10, 10))

    // Final page with exact multiple of per_page (10 items) has prev/first but NO rel="next"
    val lastPageHeader =
      "<https://api.github.com/gists?page=3&per_page=10>; rel=\"prev\", " +
        "<https://api.github.com/gists?page=1&per_page=10>; rel=\"first\""
    val lastParsed = GitHubLinkHeaderParser.parse(lastPageHeader)
    assertNull(lastParsed.nextPage)
    assertEquals(3, lastParsed.prevPage)
    assertEquals(1, lastParsed.firstPage)
    assertFalse(
      "Link header without rel=next must stop pagination even when fetchedCount == perPage",
      GitHubLinkHeaderParser.resolveHasMorePages(lastPageHeader, 10, 10),
    )

    // Bounds clamping
    assertEquals(1, GitHubPagination.sanitizePage(0))
    assertEquals(1, GitHubPagination.sanitizePage(-5))
    assertEquals(1, GitHubPagination.sanitizePerPage(0))
    assertEquals(100, GitHubPagination.sanitizePerPage(500))
  }

  @Test
  fun retrofitHttpE2E_sendsPageAndPerPageParams_parsesLinkHeaders_andPreserves304HasMore() =
    runBlocking {
      val recordedQueries = CopyOnWriteArrayList<String>()
      val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
      val cacheDir = File(context.cacheDir, "pagination_http_cache_${UUID.randomUUID()}")
      val httpCache = Cache(cacheDir, NetworkModule.HTTP_CACHE_SIZE_BYTES)
      val etagStore = NetworkModule.provideEtagCacheStore(context)
      etagStore.clearAll()

      try {
        server.createContext("/") { exchange ->
          val path = exchange.requestURI.rawPath
          val query = exchange.requestURI.rawQuery.orEmpty()
          val ifNoneMatch = exchange.requestHeaders.getFirst("If-None-Match")
          recordedQueries.add("$path?$query")

          when {
            path == "/gists" && query.contains("page=1") && query.contains("per_page=2") -> {
              if (ifNoneMatch == "\"p1-v1\"") {
                exchange.responseHeaders.add("ETag", "\"p1-v1\"")
                exchange.sendResponseHeaders(304, -1)
                exchange.close()
              } else {
                val link =
                  "<http://127.0.0.1:${server.address.port}/gists?page=2&per_page=2>; rel=\"next\", " +
                    "<http://127.0.0.1:${server.address.port}/gists?page=2&per_page=2>; rel=\"last\""
                sendJson(
                  exchange,
                  200,
                  "[${gistJson("p1_a", "Page 1 A")},${gistJson("p1_b", "Page 1 B")}]",
                  etag = "\"p1-v1\"",
                  linkHeader = link,
                )
              }
            }
            path == "/gists" && query.contains("page=2") && query.contains("per_page=2") -> {
              val link =
                "<http://127.0.0.1:${server.address.port}/gists?page=1&per_page=2>; rel=\"prev\", " +
                  "<http://127.0.0.1:${server.address.port}/gists?page=1&per_page=2>; rel=\"first\""
              sendJson(
                exchange,
                200,
                "[${gistJson("p2_a", "Page 2 A")},${gistJson("p2_b", "Page 2 B")}]",
                etag = "\"p2-v1\"",
                linkHeader = link,
              )
            }
            path == "/gists" && query.contains("page=1") && query.contains("per_page=10") -> {
              if (ifNoneMatch == "\"single-page-v1\"") {
                exchange.responseHeaders.add("ETag", "\"single-page-v1\"")
                exchange.sendResponseHeaders(304, -1)
                exchange.close()
              } else {
                sendJson(
                  exchange,
                  200,
                  "[${gistJson("only_1", "Only Gist")}]",
                  etag = "\"single-page-v1\"",
                )
              }
            }
            path.startsWith("/gists/") && path.endsWith("/star") -> {
              exchange.sendResponseHeaders(404, -1)
              exchange.close()
            }
            path.startsWith("/gists/") -> {
              val id = path.removePrefix("/gists/")
              sendJson(exchange, 200, gistJson(id, "Detail $id"))
            }
            else -> sendJson(exchange, 200, "[]")
          }
        }
        server.start()

        val client =
          NetworkModule.provideOkHttpClient(
            authInterceptor = GitHubAuthInterceptor(configPrefs),
            context = context,
            etagCacheStore = etagStore,
            cache = httpCache,
          )
        val retrofit =
          NetworkModule.provideRetrofit(
            okHttpClient = client,
            moshi = NetworkModule.provideMoshi(),
            baseUrl = "http://127.0.0.1:${server.address.port}/",
          )
        val liveRepo =
          GistRepository(
            gistDao = db.gistDao(),
            apiService = NetworkModule.provideGitHubApiService(retrofit),
            configPrefs = configPrefs,
            contentEncryptor = GistContentEncryptor(context),
            etagCacheStore = etagStore,
            httpCache = httpCache,
          )

        // Page 1 (per_page = 2): Link header reports next=2, last=2
        val page1 = liveRepo.fetchFromRemoteConditional(page = 1, perPage = 2).getOrThrow()
        assertEquals(1, page1.page)
        assertEquals(2, page1.perPage)
        assertEquals(2, page1.fetchedCount)
        assertTrue(page1.hasMorePages)
        assertEquals(2, page1.nextPage)
        assertEquals(2, page1.lastPage)

        // Page 2 (per_page = 2): Exact multiple (2 items), but Link header has NO rel="next"
        val page2 = liveRepo.fetchFromRemoteConditional(page = 2, perPage = 2).getOrThrow()
        assertEquals(2, page2.page)
        assertEquals(2, page2.fetchedCount)
        assertFalse(
          "Page 2 has no rel=next in Link header so hasMorePages must be false",
          page2.hasMorePages,
        )
        assertNotNull(liveRepo.getGist("p1_a"))
        assertNotNull(liveRepo.getGist("p2_b"))
        assertTrue(recordedQueries.any { it == "/gists?page=1&per_page=2" })
        assertTrue(recordedQueries.any { it == "/gists?page=2&per_page=2" })

        // Single-page user gets 304 on repeat -> cached hasMorePages=false is preserved
        configPrefs.setGistsListEtag(null)
        val singleFirst = liveRepo.fetchFromRemoteConditional(page = 1, perPage = 10).getOrThrow()
        assertFalse(singleFirst.hasMorePages)
        val singleSecond = liveRepo.fetchFromRemoteConditional(page = 1, perPage = 10).getOrThrow()
        assertTrue(singleSecond.wasNotModified)
        assertFalse(
          "304 on single-page account must preserve cached hasMorePages=false",
          singleSecond.hasMorePages,
        )
      } finally {
        server.stop(0)
        httpCache.close()
        cacheDir.deleteRecursively()
      }
    }

  @Test
  fun viewModel_paginatesWithConfiguredPerPage_handlesRetryOnError_andPaginatesExplorer() =
    runTest(testDispatcher) {
      fakeApi.emitLinkHeaders = true
      (1..25).forEach { idx ->
        fakeApi.gistsList.add(sampleRemoteGist("g_$idx", "Gist #$idx"))
        fakeApi.publicGistsList.add(sampleRemoteGist("pub_$idx", "Public #$idx"))
      }

      // Configure per_page = 10
      viewModel.updateGistsPerPage(10)
      assertEquals(10, viewModel.gistsPerPage.value)
      assertEquals(10, configPrefs.getGistsPerPage())

      // Refresh page 1 (10 items, 3 pages total)
      viewModel.refreshGists()
      advanceUntilIdle()
      assertEquals(1, viewModel.currentRemotePage.value)
      assertTrue(viewModel.hasMoreRemotePages.value)
      assertEquals(3, viewModel.totalKnownRemotePages.value)
      assertEquals(10, viewModel.gists.value.size)

      // Simulate transient network failure on page 2 -> page does NOT advance, loadMoreError set
      fakeApi.shouldThrowNetworkError = true
      viewModel.loadMoreGists()
      advanceUntilIdle()
      assertEquals(1, viewModel.currentRemotePage.value)
      assertNotNull(viewModel.loadMoreError.value)

      // Recover and retry page 2
      fakeApi.shouldThrowNetworkError = false
      viewModel.loadMoreGists()
      advanceUntilIdle()
      assertNull(viewModel.loadMoreError.value)
      assertEquals(2, viewModel.currentRemotePage.value)
      assertTrue(viewModel.hasMoreRemotePages.value)
      assertEquals(20, viewModel.gists.value.size)

      // Load page 3 (final 5 items) -> hasMoreRemotePages becomes false
      viewModel.loadMoreGists()
      advanceUntilIdle()
      assertEquals(3, viewModel.currentRemotePage.value)
      assertFalse(viewModel.hasMoreRemotePages.value)
      assertEquals(25, viewModel.gists.value.size)

      // Explorer pagination in PUBLIC mode fetches page 1 (10) then appends page 2 (20 total)
      viewModel.setExplorerMode(ExplorerMode.PUBLIC)
      advanceUntilIdle()
      assertEquals(1, viewModel.explorerPage.value)
      assertEquals(10, viewModel.remoteGists.value.size)
      assertTrue(viewModel.explorerHasMorePages.value)

      viewModel.loadMoreRemoteGists()
      advanceUntilIdle()
      assertEquals(2, viewModel.explorerPage.value)
      assertEquals(20, viewModel.remoteGists.value.size)
      assertTrue(viewModel.explorerHasMorePages.value)

      // Page 3 of explorer finishes with 25 items and no more pages
      viewModel.loadMoreRemoteGists()
      advanceUntilIdle()
      assertEquals(3, viewModel.explorerPage.value)
      assertEquals(25, viewModel.remoteGists.value.size)
      assertFalse(viewModel.explorerHasMorePages.value)
    }

  @Test
  fun composeUI_rendersPaginationFooter_andPageStatus() {
    var loadMoreClicks = 0
    val localItem = sampleLocalGist("local_1", "Paginated Local Gist")
    composeTestRule.setContent {
      MyApplicationTheme {
        GistListView(
          gists = listOf(localItem),
          hasMorePages = true,
          isLoadingMore = false,
          onLoadMore = { loadMoreClicks++ },
          currentPage = 1,
          totalKnownPages = 4,
          autoLoadMoreOnScroll = false,
        )
      }
    }

    composeTestRule.onNodeWithTag("load_more_gists_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("pagination_page_status").assertIsDisplayed()
    composeTestRule.onNodeWithText("Page 1 of 4 loaded").assertIsDisplayed()
    assertEquals(1, loadMoreClicks)
  }

  @Test
  fun composeUI_rendersRetryButtonWhenLoadMoreFails() {
    var retryClicks = 0
    val localItem = sampleLocalGist("local_1", "Paginated Local Gist")
    composeTestRule.setContent {
      MyApplicationTheme {
        GistListView(
          gists = listOf(localItem),
          hasMorePages = true,
          isLoadingMore = false,
          onLoadMore = { retryClicks++ },
          currentPage = 2,
          loadMoreError = "Network unavailable",
          autoLoadMoreOnScroll = false,
        )
      }
    }

    composeTestRule.onNodeWithTag("retry_load_more_button").assertIsDisplayed().performClick()
    assertEquals(1, retryClicks)
  }

  @Test
  fun composeUI_rendersExplorerItemsBeyondTen_andLoadMoreButton() {
    var explorerLoadMoreClicks = 0
    val explorerItems = (1..12).map { sampleRemoteGist("exp_$it", "Explorer Gist $it") }
    composeTestRule.setContent {
      MyApplicationTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          GitHubGistApiList(
            gists = explorerItems,
            isFetching = false,
            error = null,
            onRefresh = {},
            isForking = null,
            onForkClick = {},
            explorerPage = 1,
            hasMorePages = true,
            isLoadingMore = false,
            onLoadMore = { explorerLoadMoreClicks++ },
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("remote_gist_card_exp_12").assertExists()
    composeTestRule
      .onNodeWithTag("explorer_load_more_button")
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    assertEquals(1, explorerLoadMoreClicks)
  }

  @Test
  fun composeUI_rendersConfigPaginationCard_andUpdatesPerPageSelection() {
    var selectedPerPage = 30
    composeTestRule.setContent {
      MyApplicationTheme {
        ConfigPaginationCard(
          selectedPerPage = selectedPerPage,
          onPerPageChange = { selectedPerPage = it },
        )
      }
    }

    composeTestRule.onNodeWithTag("config_pagination_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("per_page_chip_50").assertIsDisplayed().performClick()
    assertEquals(50, selectedPerPage)
  }

  private fun sendJson(
    exchange: HttpExchange,
    statusCode: Int,
    json: String,
    etag: String? = null,
    linkHeader: String? = null,
  ) {
    val bytes = json.toByteArray(Charsets.UTF_8)
    exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    if (etag != null) exchange.responseHeaders.add("ETag", etag)
    if (linkHeader != null) exchange.responseHeaders.add("Link", linkHeader)
    exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
    exchange.responseBody.use { out -> out.write(bytes) }
  }

  private fun gistJson(id: String, description: String): String =
    """
      {
        "id": "$id",
        "description": "$description",
        "html_url": "https://gist.github.com/octocat/$id",
        "url": "https://api.github.com/gists/$id",
        "created_at": "2026-08-01T10:00:00Z",
        "updated_at": "2026-08-01T10:00:00Z",
        "node_id": "node_$id",
        "public": true,
        "owner": { "login": "octocat", "id": 1, "avatar_url": "" },
        "files": {
          "$id.kt": {
            "filename": "$id.kt",
            "type": "text/plain",
            "language": "Kotlin",
            "raw_url": "",
            "size": 10,
            "content": "val x = 1"
          }
        }
      }
    """
      .trimIndent()

  private fun sampleRemoteGist(id: String, description: String): GistResponse =
    GistResponse(
      id = id,
      description = description,
      htmlUrl = "https://gist.github.com/testUser/$id",
      url = "https://api.github.com/gists/$id",
      createdAt = "2026-08-01T10:00:00Z",
      updatedAt = "2026-08-01T10:00:00Z",
      nodeId = "node_$id",
      isPublic = true,
      owner = GistOwnerResponse("testUser", 12345, ""),
      files =
        mapOf(
          "$id.kt" to
            GistFileResponse(
              filename = "$id.kt",
              type = "text/plain",
              language = "Kotlin",
              rawUrl = "",
              size = 12L,
              content = "val id = \"$id\"",
            ),
        ),
    )

  private fun sampleLocalGist(id: String, description: String): GistWithFiles =
    GistWithFiles(
      gist =
        GistEntity(
          id = id,
          description = description,
          htmlUrl = "https://gist.github.com/testUser/$id",
          url = "https://api.github.com/gists/$id",
          createdAt = "2026-08-01T10:00:00Z",
          updatedAt = "2026-08-01T10:00:00Z",
          nodeId = "node_$id",
          isPublic = true,
          isPinned = false,
          isLocalOnly = false,
          isDirty = false,
          isDeleted = false,
          isStarred = false,
          isStarredDirty = false,
          tags = emptyList(),
          ownerLogin = "testUser",
          ownerId = 12345,
          ownerAvatarUrl = "",
        ),
      files =
        listOf(
          GistFileEntity(
            fileId = "file_$id",
            gistId = id,
            filename = "$id.kt",
            type = "text/plain",
            language = "Kotlin",
            rawUrl = "",
            size = 10L,
            content = "val id = 1",
          ),
        ),
    )
}
