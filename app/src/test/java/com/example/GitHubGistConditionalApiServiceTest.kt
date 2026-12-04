package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistCommentEntity
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.api.ConditionalApiResult
import com.example.data.remote.api.GitHubApiService
import com.example.data.remote.api.GitHubGistConditionalApiService
import com.example.data.remote.api.GitHubHttpHeaders
import com.example.data.remote.api.toConditionalApiResult
import com.example.data.remote.cache.EtagCacheStore
import com.example.data.remote.interceptor.GitHubAuthInterceptor
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.deleteGistComment
import com.example.data.repository.fetchGistComments
import com.example.data.repository.fetchPublicGistsConditional
import com.example.data.repository.fetchUserGistsConditional
import com.example.data.repository.getGistCommentsEtag
import com.example.data.repository.postGistComment
import com.example.data.repository.updateGistComment
import com.example.di.NetworkModule
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import okhttp3.Cache
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.HttpException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubGistConditionalApiServiceTest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var etagCacheStore: EtagCacheStore
  private lateinit var httpCache: Cache
  private lateinit var cacheDir: File
  private lateinit var server: HttpServer
  private lateinit var conditionalApi: GitHubGistConditionalApiService
  private lateinit var gitHubApiService: GitHubApiService
  private lateinit var repository: GistRepository

  private val recordedRequests = CopyOnWriteArrayList<RecordedRequest>()
  private val handlerRef = AtomicReference<(HttpExchange) -> Unit>()

  private data class RecordedRequest(
    val method: String,
    val path: String,
    val query: String?,
    val ifNoneMatch: String?,
    val ifModifiedSince: String?,
    val authorization: String?,
  )

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    configPrefs = ConfigPrefs(context)
    configPrefs.clear()
    configPrefs.setGithubToken("ghp_conditional_test_token")
    configPrefs.setOwnerLogin("octocat")
    configPrefs.setOwnerId(1)

    etagCacheStore = NetworkModule.provideEtagCacheStore(context)
    etagCacheStore.clearAll()
    etagCacheStore.resetStats()

    cacheDir = File(context.cacheDir, "conditional_api_cache_${UUID.randomUUID()}")
    httpCache = Cache(cacheDir, NetworkModule.HTTP_CACHE_SIZE_BYTES)
    recordedRequests.clear()

    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
      recordedRequests.add(
        RecordedRequest(
          method = exchange.requestMethod,
          path = exchange.requestURI.rawPath,
          query = exchange.requestURI.rawQuery,
          ifNoneMatch = exchange.requestHeaders.getFirst(GitHubHttpHeaders.HEADER_IF_NONE_MATCH),
          ifModifiedSince =
            exchange.requestHeaders.getFirst(GitHubHttpHeaders.HEADER_IF_MODIFIED_SINCE),
          authorization = exchange.requestHeaders.getFirst("Authorization"),
        ),
      )
      val handler = handlerRef.get()
      if (handler != null) {
        handler.invoke(exchange)
      } else {
        sendJson(exchange, 200, "[]")
      }
    }
    server.start()

    val baseUrl = "http://127.0.0.1:${server.address.port}/"
    val okHttpClient =
      NetworkModule.provideOkHttpClient(
        authInterceptor = GitHubAuthInterceptor(configPrefs),
        context = context,
        etagCacheStore = etagCacheStore,
        cache = httpCache,
      )
    val retrofit =
      NetworkModule.provideRetrofit(
        okHttpClient = okHttpClient,
        moshi = NetworkModule.provideMoshi(),
        baseUrl = baseUrl,
      )
    conditionalApi = NetworkModule.provideGitHubGistConditionalApiService(retrofit)
    gitHubApiService = NetworkModule.provideGitHubApiService(retrofit)
    repository =
      GistRepository(
        gistDao = db.gistDao(),
        apiService = gitHubApiService,
        configPrefs = configPrefs,
        contentEncryptor = GistContentEncryptor(context),
        syncHistoryDao = db.syncHistoryDao(),
        gistCommentDao = db.gistCommentDao(),
        etagCacheStore = etagCacheStore,
        httpCache = httpCache,
      )
  }

  @After
  fun tearDown() {
    server.stop(0)
    httpCache.close()
    cacheDir.deleteRecursively()
    db.close()
    configPrefs.clear()
    etagCacheStore.clearAll()
  }

  @Test
  fun conditionalService_sendsIfNoneMatchAndIfModifiedSinceHeaders_andMaps200Vs304() = runBlocking {
    val activeEtag = AtomicReference("W/\"gists-etag-1\"")
    val lastModifiedHeader = "Wed, 01 Jul 2026 12:00:00 GMT"
    val linkHeader = "<https://api.github.com/gists?page=2&per_page=15>; rel=\"next\""

    handlerRef.set { exchange ->
      val path = exchange.requestURI.rawPath
      val clientEtag = exchange.requestHeaders.getFirst(GitHubHttpHeaders.HEADER_IF_NONE_MATCH)
      when {
        path == "/gists" && clientEtag == activeEtag.get() -> {
          exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_ETAG, activeEtag.get())
          exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_LAST_MODIFIED, lastModifiedHeader)
          exchange.sendResponseHeaders(304, -1)
          exchange.close()
        }
        path == "/gists" -> {
          exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_LAST_MODIFIED, lastModifiedHeader)
          exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_LINK, linkHeader)
          sendJson(
            exchange,
            200,
            "[${gistJson("cond_1", "Conditional Gist", "main.kt", "val c = 1")}]",
            etag = activeEtag.get(),
          )
        }
        path == "/gists/cond_1" && clientEtag == "\"detail-v1\"" -> {
          exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_ETAG, "\"detail-v1\"")
          exchange.sendResponseHeaders(304, -1)
          exchange.close()
        }
        path == "/gists/cond_1" -> {
          sendJson(
            exchange,
            200,
            gistJson("cond_1", "Conditional Gist", "main.kt", "val c = 1"),
            etag = "\"detail-v1\"",
          )
        }
        else -> sendJson(exchange, 404, "{\"message\":\"Not Found\"}")
      }
    }

    // 1. Initial list fetch -> Modified with ETag, Last-Modified, and Link headers
    val firstResult =
      conditionalApi
        .fetchGists(
          ifNoneMatch = null,
          ifModifiedSince = lastModifiedHeader,
          page = 1,
          perPage = 15,
          since = "2026-01-01T00:00:00Z",
        )
        .toConditionalApiResult()
    assertTrue(firstResult is ConditionalApiResult.Modified)
    val modified = firstResult as ConditionalApiResult.Modified<List<GistResponse>>
    assertEquals(1, modified.data.size)
    assertEquals("W/\"gists-etag-1\"", modified.eTag)
    assertEquals(lastModifiedHeader, modified.lastModified)
    assertEquals(linkHeader, modified.linkHeader)
    val firstReq = recordedRequests.last()
    assertEquals("Bearer ghp_conditional_test_token", firstReq.authorization)
    assertEquals(lastModifiedHeader, firstReq.ifModifiedSince)
    assertTrue(firstReq.query.orEmpty().contains("page=1"))
    assertTrue(firstReq.query.orEmpty().contains("per_page=15"))

    // 2. Revalidation with matching ETag -> NotModified (304)
    val secondResult =
      conditionalApi
        .fetchGists(ifNoneMatch = modified.eTag, page = 1, perPage = 15)
        .toConditionalApiResult()
    assertTrue(secondResult is ConditionalApiResult.NotModified)
    assertEquals("W/\"gists-etag-1\"", recordedRequests.last().ifNoneMatch)

    // 3. Single gist 200 -> 304 flow
    val detailModified =
      conditionalApi.fetchGist(id = "cond_1").toConditionalApiResult()
        as ConditionalApiResult.Modified
    assertEquals("\"detail-v1\"", detailModified.eTag)
    val detail304 =
      conditionalApi
        .fetchGist(id = "cond_1", ifNoneMatch = detailModified.eTag)
        .toConditionalApiResult()
    assertTrue(detail304 is ConditionalApiResult.NotModified)

    // 4. Error HTTP status maps to HttpException
    var thrownCode: Int? = null
    try {
      conditionalApi.fetchGist(id = "missing_id").toConditionalApiResult()
    } catch (e: HttpException) {
      thrownCode = e.code()
    }
    assertEquals(404, thrownCode)
  }

  @Test
  fun conditionalService_coversPublicStarredUserCommitsRevisionCommentsAndUserEndpoints() =
    runBlocking {
      handlerRef.set { exchange ->
        val path = exchange.requestURI.rawPath
        val clientEtag = exchange.requestHeaders.getFirst(GitHubHttpHeaders.HEADER_IF_NONE_MATCH)
        if (clientEtag != null) {
          exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_ETAG, clientEtag)
          exchange.sendResponseHeaders(304, -1)
          exchange.close()
          return@set
        }
        when (path) {
          "/gists/public",
          "/gists/starred",
          "/users/octocat/gists" ->
            sendJson(
              exchange,
              200,
              "[${gistJson("g_ep", "Endpoint", "a.kt", "val a = 1")}]",
              "\"e1\"",
            )
          "/gists/g_ep/commits" ->
            sendJson(
              exchange,
              200,
              "[{\"version\":\"sha1\",\"committed_at\":\"2026-08-01T00:00:00Z\"}]",
              "\"c1\"",
            )
          "/gists/g_ep/sha1" ->
            sendJson(exchange, 200, gistJson("g_ep", "Rev", "a.kt", "val a = 1"), "\"r1\"")
          "/gists/g_ep/comments" ->
            sendJson(exchange, 200, "[{\"id\":1,\"body\":\"Nice snippet\"}]", "\"cm1\"")
          "/user" -> sendJson(exchange, 200, "{\"login\":\"octocat\",\"id\":1}", "\"u1\"")
          else -> sendJson(exchange, 404, "{}")
        }
      }

      assertTrue(
        conditionalApi.fetchPublicGists(page = 1, perPage = 10).toConditionalApiResult()
          is ConditionalApiResult.Modified,
      )
      assertTrue(
        conditionalApi.fetchPublicGists(ifNoneMatch = "\"e1\"").toConditionalApiResult()
          is ConditionalApiResult.NotModified,
      )

      assertTrue(
        conditionalApi.fetchStarredGists(page = 1, perPage = 10).toConditionalApiResult()
          is ConditionalApiResult.Modified,
      )
      assertTrue(
        conditionalApi.fetchStarredGists(ifNoneMatch = "\"e1\"").toConditionalApiResult()
          is ConditionalApiResult.NotModified,
      )

      assertTrue(
        conditionalApi.fetchUserGists("octocat", page = 1, perPage = 10).toConditionalApiResult()
          is ConditionalApiResult.Modified,
      )
      assertTrue(
        conditionalApi.fetchUserGists("octocat", ifNoneMatch = "\"e1\"").toConditionalApiResult()
          is ConditionalApiResult.NotModified,
      )

      assertTrue(
        conditionalApi.fetchGistCommits("g_ep", page = 1, perPage = 10).toConditionalApiResult()
          is ConditionalApiResult.Modified,
      )
      assertTrue(
        conditionalApi.fetchGistCommits("g_ep", ifNoneMatch = "\"c1\"").toConditionalApiResult()
          is ConditionalApiResult.NotModified,
      )

      assertTrue(
        conditionalApi.fetchGistRevision("g_ep", "sha1").toConditionalApiResult()
          is ConditionalApiResult.Modified,
      )
      assertTrue(
        conditionalApi
          .fetchGistRevision("g_ep", "sha1", ifNoneMatch = "\"r1\"")
          .toConditionalApiResult() is ConditionalApiResult.NotModified,
      )

      assertTrue(
        conditionalApi.fetchGistComments("g_ep").toConditionalApiResult()
          is ConditionalApiResult.Modified,
      )
      assertTrue(
        conditionalApi.fetchGistComments("g_ep", ifNoneMatch = "\"cm1\"").toConditionalApiResult()
          is ConditionalApiResult.NotModified,
      )

      assertTrue(
        conditionalApi.fetchAuthenticatedUser().toConditionalApiResult()
          is ConditionalApiResult.Modified,
      )
      assertTrue(
        conditionalApi.fetchAuthenticatedUser(ifNoneMatch = "\"u1\"").toConditionalApiResult()
          is ConditionalApiResult.NotModified,
      )
    }

  @Test
  fun repository_fetchPublicAndUserGistsConditional_cachesPageEtagsAndHandles304() = runBlocking {
    val publicEtag = AtomicReference("\"pub-v1\"")
    val userEtag = AtomicReference("\"usr-v1\"")
    val publicHits = AtomicInteger(0)

    handlerRef.set { exchange ->
      val path = exchange.requestURI.rawPath
      val clientEtag = exchange.requestHeaders.getFirst(GitHubHttpHeaders.HEADER_IF_NONE_MATCH)
      when (path) {
        "/gists/public" -> {
          val expected = publicEtag.get()
          if (clientEtag == expected) {
            exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_ETAG, expected)
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
          } else {
            publicHits.incrementAndGet()
            exchange.responseHeaders.add(
              GitHubHttpHeaders.HEADER_LINK,
              "<https://api.github.com/gists/public?page=2&per_page=10>; rel=\"next\"",
            )
            sendJson(
              exchange,
              200,
              "[${gistJson("pub_1", "Public 1", "pub.kt", "val p = 1")}]",
              etag = expected,
            )
          }
        }
        "/users/octocat/gists" -> {
          val expected = userEtag.get()
          if (clientEtag == expected) {
            exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_ETAG, expected)
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
          } else {
            sendJson(
              exchange,
              200,
              "[${gistJson("usr_1", "User 1", "usr.kt", "val u = 1")}]",
              etag = expected,
            )
          }
        }
        else -> sendJson(exchange, 404, "{}")
      }
    }

    val pubFirst = repository.fetchPublicGistsConditional(page = 1, perPage = 10).getOrThrow()
    assertTrue(pubFirst is ConditionalApiResult.Modified)
    assertTrue((pubFirst as ConditionalApiResult.Modified).data.hasMorePages)
    assertEquals(1, publicHits.get())

    val pubSecond = repository.fetchPublicGistsConditional(page = 1, perPage = 10).getOrThrow()
    assertTrue(pubSecond is ConditionalApiResult.NotModified)
    assertEquals(1, publicHits.get())

    publicEtag.set("\"pub-v2\"")
    val pubThird = repository.fetchPublicGistsConditional(page = 1, perPage = 10).getOrThrow()
    assertTrue(pubThird is ConditionalApiResult.Modified)
    assertEquals(2, publicHits.get())

    val userFirst =
      repository
        .fetchUserGistsConditional(username = "@octocat", page = 1, perPage = 10)
        .getOrThrow()
    assertTrue(userFirst is ConditionalApiResult.Modified)
    val userSecond =
      repository
        .fetchUserGistsConditional(username = "octocat", page = 1, perPage = 10)
        .getOrThrow()
    assertTrue(userSecond is ConditionalApiResult.NotModified)
  }

  @Test
  fun repository_fetchGistComments_usesEtag304ShortCircuit_andInvalidatesOnCommentMutations() =
    runBlocking {
      val gistId = "gist_comments_etag_1"
      val commentsEtag = AtomicReference("\"comments-v1\"")
      val serverComments =
        mutableListOf(Triple(10L, "First remote comment", "2026-09-01T10:00:00Z"))

      handlerRef.set { exchange ->
        val method = exchange.requestMethod
        val path = exchange.requestURI.rawPath
        val clientEtag = exchange.requestHeaders.getFirst(GitHubHttpHeaders.HEADER_IF_NONE_MATCH)
        when {
          method == "GET" && path == "/gists/$gistId/comments" -> {
            val expected = commentsEtag.get()
            if (clientEtag == expected) {
              exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_ETAG, expected)
              exchange.sendResponseHeaders(304, -1)
              exchange.close()
            } else {
              val bodyJson =
                serverComments.joinToString(prefix = "[", postfix = "]") { (id, body, ts) ->
                  """{"id":$id,"body":"$body","created_at":"$ts","updated_at":"$ts","user":{"login":"octocat","id":1}}"""
                }
              sendJson(exchange, 200, bodyJson, etag = expected)
            }
          }
          method == "POST" && path == "/gists/$gistId/comments" -> {
            serverComments.add(Triple(11L, "Posted comment", "2026-09-01T11:00:00Z"))
            commentsEtag.set("\"comments-v2\"")
            sendJson(
              exchange,
              201,
              """{"id":11,"body":"Posted comment","created_at":"2026-09-01T11:00:00Z","updated_at":"2026-09-01T11:00:00Z","user":{"login":"octocat","id":1}}""",
            )
          }
          method == "PATCH" && path == "/gists/$gistId/comments/11" -> {
            commentsEtag.set("\"comments-v3\"")
            sendJson(
              exchange,
              200,
              """{"id":11,"body":"Edited comment","created_at":"2026-09-01T11:00:00Z","updated_at":"2026-09-01T12:00:00Z","user":{"login":"octocat","id":1}}""",
            )
          }
          method == "DELETE" && path == "/gists/$gistId/comments/11" -> {
            serverComments.removeAll { it.first == 11L }
            commentsEtag.set("\"comments-v4\"")
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
          }
          else -> sendJson(exchange, 404, "{}")
        }
      }

      // 1. Initial fetch caches comments + ETag
      val firstFetch = repository.fetchGistComments(gistId).getOrThrow()
      assertEquals(1, firstFetch.size)
      assertEquals("\"comments-v1\"", repository.getGistCommentsEtag(gistId))

      // Add an unsynced local-only comment in Room that must survive 304 short-circuit
      db
        .gistCommentDao()
        .insertComment(
          GistCommentEntity(
            id = -99L,
            gistId = gistId,
            body = "Local queued draft note",
            authorLogin = "octocat",
            createdAt = "2026-09-01T10:30:00Z",
            updatedAt = "2026-09-01T10:30:00Z",
            isLocalOnly = true,
          ),
        )

      // 2. Second fetch sends If-None-Match, gets 304, preserves both cached & local comments
      val secondFetch = repository.fetchGistComments(gistId).getOrThrow()
      assertEquals("\"comments-v1\"", recordedRequests.last().ifNoneMatch)
      assertEquals(2, secondFetch.size)
      assertTrue(secondFetch.any { it.id == -99L && it.body == "Local queued draft note" })

      // 3. Post, update, and delete invalidate stored comment ETag cleanly
      assertTrue(repository.postGistComment(gistId, "Posted comment").isSuccess)
      assertNull(repository.getGistCommentsEtag(gistId))

      val afterPostFetch = repository.fetchGistComments(gistId).getOrThrow()
      assertEquals("\"comments-v2\"", repository.getGistCommentsEtag(gistId))
      assertTrue(afterPostFetch.any { it.id == 11L })

      assertTrue(repository.updateGistComment(gistId, 11L, "Edited comment").isSuccess)
      assertNull(repository.getGistCommentsEtag(gistId))

      assertTrue(repository.deleteGistComment(gistId, 11L).isSuccess)
      assertNull(repository.getGistCommentsEtag(gistId))
    }

  private fun sendJson(
    exchange: HttpExchange,
    statusCode: Int,
    json: String,
    etag: String? = null,
  ) {
    val bytes = json.toByteArray(Charsets.UTF_8)
    exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    if (etag != null) {
      exchange.responseHeaders.add(GitHubHttpHeaders.HEADER_ETAG, etag)
    }
    exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
    exchange.responseBody.use { out -> out.write(bytes) }
  }

  private fun gistJson(id: String, description: String, filename: String, content: String): String {
    return """
      {
        "id": "$id",
        "description": "$description",
        "html_url": "https://gist.github.com/octocat/$id",
        "url": "https://api.github.com/gists/$id",
        "created_at": "2026-08-01T10:00:00Z",
        "updated_at": "2026-08-01T10:00:00Z",
        "node_id": "node_$id",
        "public": true,
        "owner": {
          "login": "octocat",
          "id": 1,
          "avatar_url": "https://github.com/octocat.png"
        },
        "files": {
          "$filename": {
            "filename": "$filename",
            "type": "text/plain",
            "language": "Kotlin",
            "raw_url": "https://gist.githubusercontent.com/raw/$id/$filename",
            "size": ${content.length},
            "content": "$content"
          }
        }
      }
    """
      .trimIndent()
  }
}
