package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.api.GitHubApiService
import com.example.data.remote.cache.EtagCacheStore
import com.example.data.remote.interceptor.ETagCacheControlNetworkInterceptor
import com.example.data.remote.interceptor.ETagConditionalCacheInterceptor
import com.example.data.remote.interceptor.GitHubAuthInterceptor
import com.example.data.remote.model.GistFileRequest
import com.example.data.remote.model.UpdateGistRequest
import com.example.data.repository.GistRepository
import com.example.data.repository.fetchFromRemoteConditional
import com.example.data.repository.fetchStarredGists
import com.example.data.repository.syncWithGitHub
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
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RetrofitETagConditionalCachingE2ETest {

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var etagCacheStore: EtagCacheStore
  private lateinit var httpCache: Cache
  private lateinit var cacheDir: File
  private lateinit var server: HttpServer
  private lateinit var apiService: GitHubApiService
  private lateinit var repository: GistRepository

  private val recordedRequests = CopyOnWriteArrayList<RecordedHttpRequest>()
  private val handlerRef = AtomicReference<(HttpExchange) -> Unit>()

  private data class RecordedHttpRequest(
    val method: String,
    val pathWithQuery: String,
    val ifNoneMatch: String?,
    val cacheControl: String?,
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
    configPrefs.setGithubToken("ghp_retrofit_etag_e2e_token")

    etagCacheStore = NetworkModule.provideEtagCacheStore(context)
    etagCacheStore.clearAll()
    etagCacheStore.resetStats()

    cacheDir = File(context.cacheDir, "test_http_cache_${UUID.randomUUID()}")
    httpCache = Cache(cacheDir, NetworkModule.HTTP_CACHE_SIZE_BYTES)

    recordedRequests.clear()
    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
      val query = exchange.requestURI.rawQuery
      val pathWithQuery =
        if (query.isNullOrBlank()) exchange.requestURI.rawPath
        else "${exchange.requestURI.rawPath}?$query"
      recordedRequests.add(
        RecordedHttpRequest(
          method = exchange.requestMethod,
          pathWithQuery = pathWithQuery,
          ifNoneMatch = exchange.requestHeaders.getFirst("If-None-Match"),
          cacheControl = exchange.requestHeaders.getFirst("Cache-Control"),
          authorization = exchange.requestHeaders.getFirst("Authorization"),
        ),
      )
      val customHandler = handlerRef.get()
      if (customHandler != null) {
        customHandler.invoke(exchange)
      } else {
        sendJson(exchange, 200, "[]")
      }
    }
    server.start()

    val baseUrl = "http://127.0.0.1:${server.address.port}/"
    val authInterceptor = GitHubAuthInterceptor(configPrefs)
    val okHttpClient =
      NetworkModule.provideOkHttpClient(
        authInterceptor = authInterceptor,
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
    apiService = NetworkModule.provideGitHubApiService(retrofit)
    repository =
      GistRepository(
        gistDao = db.gistDao(),
        apiService = apiService,
        configPrefs = configPrefs,
        contentEncryptor = GistContentEncryptor(context),
        syncHistoryDao = db.syncHistoryDao(),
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
  fun networkModule_configuresIsolatedHttpCacheAndEtagInterceptors() {
    val authInterceptor = GitHubAuthInterceptor(configPrefs)
    val client = NetworkModule.provideOkHttpClient(authInterceptor, context)

    assertNotNull("OkHttpClient must configure an HTTP disk cache", client.cache)
    assertEquals(NetworkModule.HTTP_CACHE_DIR_NAME, client.cache!!.directory.name)
    assertEquals(15_000, client.connectTimeoutMillis)
    assertEquals(15_000, client.readTimeoutMillis)
    assertEquals(15_000, client.writeTimeoutMillis)
    assertTrue(
      "Application interceptors must include ETagConditionalCacheInterceptor",
      client.interceptors.any { it is ETagConditionalCacheInterceptor },
    )
    assertTrue(
      "Network interceptors must include ETagCacheControlNetworkInterceptor",
      client.networkInterceptors.any { it is ETagCacheControlNetworkInterceptor },
    )
  }

  @Test
  fun retrofitClient_revalidatesStandardGetWithIfNoneMatch_andServesCachedBodyOn304() =
    runBlocking {
      val currentEtag = AtomicReference("\"gist-detail-v1\"")
      val currentDescription = AtomicReference("Initial cached description")
      val bodyBytesServed = AtomicInteger(0)

      handlerRef.set { exchange ->
        val expectedEtag = currentEtag.get()
        val clientEtag = exchange.requestHeaders.getFirst("If-None-Match")
        if (clientEtag == expectedEtag) {
          exchange.responseHeaders.add("ETag", expectedEtag)
          exchange.sendResponseHeaders(304, -1)
          exchange.close()
        } else {
          val body = gistJson("g_cache_1", currentDescription.get(), "main.kt", "val v = 1")
          bodyBytesServed.addAndGet(body.toByteArray(Charsets.UTF_8).size)
          sendJson(exchange, 200, body, etag = expectedEtag)
        }
      }

      // 1. First call fetches 200 OK and populates OkHttp disk cache + EtagCacheStore
      val first = apiService.getGist("g_cache_1")
      assertEquals("Initial cached description", first.description)
      assertEquals(1, etagCacheStore.stats.value.freshNetworkResponses)
      assertEquals(0, etagCacheStore.stats.value.notModifiedHits)
      val bytesAfterFirst = bodyBytesServed.get()
      assertTrue(bytesAfterFirst > 0)

      // 2. Second call sends If-None-Match automatically, gets 304, and serves cached body
      val second = apiService.getGist("g_cache_1")
      assertEquals("Initial cached description", second.description)
      assertEquals("\"gist-detail-v1\"", recordedRequests.last().ifNoneMatch)
      assertEquals(
        "Zero additional response body bytes should be transferred on 304",
        bytesAfterFirst,
        bodyBytesServed.get(),
      )
      assertEquals(1, etagCacheStore.stats.value.notModifiedHits)

      // 3. Server resource changes -> third call gets fresh 200 OK with updated content
      currentEtag.set("\"gist-detail-v2\"")
      currentDescription.set("Updated remote description")
      val third = apiService.getGist("g_cache_1")
      assertEquals("Updated remote description", third.description)
      assertEquals("\"gist-detail-v1\"", recordedRequests.last().ifNoneMatch)
      assertEquals(2, etagCacheStore.stats.value.freshNetworkResponses)
    }

  @Test
  fun syncWithGitHub_e2e_shortCircuitsList304_perGist304_andInvalidatesOnMutation() = runBlocking {
    val listEtag = AtomicReference("W/\"list-v1\"")
    val g1Etag = AtomicReference("\"g1-v1\"")
    val g2Etag = AtomicReference("\"g2-v1\"")
    val g1Content = AtomicReference("val one = 1")
    val g2Content = AtomicReference("val two = 2")
    val g1BodyServedCount = AtomicInteger(0)
    val g2BodyServedCount = AtomicInteger(0)

    handlerRef.set { exchange ->
      val method = exchange.requestMethod
      val path = exchange.requestURI.rawPath
      val clientEtag = exchange.requestHeaders.getFirst("If-None-Match")

      when {
        method == "GET" && path == "/gists" -> {
          val expected = listEtag.get()
          if (clientEtag == expected) {
            exchange.responseHeaders.add("ETag", expected)
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
          } else {
            val listBody =
              "[${gistJson("g1", "First Gist", "one.kt", "")},${gistJson("g2", "Second Gist", "two.kt", "")}]"
            sendJson(exchange, 200, listBody, etag = expected)
          }
        }
        method == "GET" && path == "/gists/g1" -> {
          val expected = g1Etag.get()
          if (clientEtag == expected) {
            exchange.responseHeaders.add("ETag", expected)
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
          } else {
            g1BodyServedCount.incrementAndGet()
            sendJson(
              exchange,
              200,
              gistJson("g1", "First Gist", "one.kt", g1Content.get()),
              etag = expected,
            )
          }
        }
        method == "GET" && path == "/gists/g2" -> {
          val expected = g2Etag.get()
          if (clientEtag == expected) {
            exchange.responseHeaders.add("ETag", expected)
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
          } else {
            g2BodyServedCount.incrementAndGet()
            sendJson(
              exchange,
              200,
              gistJson("g2", "Second Gist", "two.kt", g2Content.get()),
              etag = expected,
            )
          }
        }
        method == "GET" && path.endsWith("/star") -> {
          exchange.sendResponseHeaders(404, -1)
          exchange.close()
        }
        method == "PATCH" && path == "/gists/g1" -> {
          g1Content.set("val one = 99")
          g1Etag.set("\"g1-v2\"")
          listEtag.set("W/\"list-v3\"")
          sendJson(exchange, 200, gistJson("g1", "First Gist Edited", "one.kt", "val one = 99"))
        }
        else -> sendJson(exchange, 200, "{}")
      }
    }

    // 1. Initial sync downloads list + both gist details into Room
    val firstSync = repository.syncWithGitHub(trigger = "MANUAL")
    assertTrue(firstSync.isSuccess)
    assertEquals(1, g1BodyServedCount.get())
    assertEquals(1, g2BodyServedCount.get())
    assertEquals("val one = 1", repository.getGist("g1")?.files?.first()?.content)
    assertEquals("val two = 2", repository.getGist("g2")?.files?.first()?.content)

    // 2. Second sync gets 304 Not Modified on /gists -> zero per-gist detail requests
    val requestsBeforeSecondSync = recordedRequests.size
    val secondSync = repository.syncWithGitHub(trigger = "MANUAL")
    assertTrue(secondSync.isSuccess)
    assertTrue(
      "Sync result should note 304 Not Modified",
      secondSync.getOrNull()?.contains("304") == true,
    )
    assertEquals(
      "Only a single conditional GET /gists request should run on 304",
      requestsBeforeSecondSync + 1,
      recordedRequests.size,
    )
    assertEquals("W/\"list-v1\"", recordedRequests.last().ifNoneMatch)

    // 3. Only g2 changes on server -> g1 returns 304 (0 body bytes), g2 returns 200 with updated
    // content
    listEtag.set("W/\"list-v2\"")
    g2Etag.set("\"g2-v2\"")
    g2Content.set("val two = 200")
    val thirdSync = repository.syncWithGitHub(trigger = "MANUAL")
    assertTrue(thirdSync.isSuccess)
    assertEquals("Unchanged g1 must NOT re-download full body on 304", 1, g1BodyServedCount.get())
    assertEquals("Changed g2 must download updated body", 2, g2BodyServedCount.get())
    assertEquals("val one = 1", repository.getGist("g1")?.files?.first()?.content)
    assertEquals("val two = 200", repository.getGist("g2")?.files?.first()?.content)

    // 4. Local mutation + sync pushes PATCH /gists/g1, invalidates ETags, and aligns with server
    repository.updateGistLocal(
      id = "g1",
      description = "First Gist Edited",
      files = listOf("one.kt" to "val one = 99"),
      isPublic = true,
      isPinned = false,
    )
    val fourthSync = repository.syncWithGitHub(trigger = "MANUAL")
    assertTrue(fourthSync.isSuccess)
    assertEquals("W/\"list-v3\"", configPrefs.getGistsListEtag())
    assertEquals("val one = 99", repository.getGist("g1")?.files?.first()?.content)
  }

  @Test
  fun paginationAndStarredAndLogout_handlePerPageEtagsAndEvictCachesSafely() = runBlocking {
    val page2Hits = AtomicInteger(0)
    val starredHits = AtomicInteger(0)

    handlerRef.set { exchange ->
      val path = exchange.requestURI.rawPath
      val query = exchange.requestURI.rawQuery.orEmpty()
      val clientEtag = exchange.requestHeaders.getFirst("If-None-Match")

      when {
        path == "/gists" && query.contains("page=2") -> {
          val expected = "W/\"page2-v1\""
          if (clientEtag == expected) {
            exchange.responseHeaders.add("ETag", expected)
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
          } else {
            page2Hits.incrementAndGet()
            sendJson(
              exchange,
              200,
              "[${gistJson("g_p2", "Page 2 Gist", "p2.kt", "val p = 2")}]",
              etag = expected,
            )
          }
        }
        path == "/gists/starred" -> {
          val expected = "W/\"starred-v1\""
          if (clientEtag == expected) {
            exchange.responseHeaders.add("ETag", expected)
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
          } else {
            starredHits.incrementAndGet()
            sendJson(
              exchange,
              200,
              "[${gistJson("g_star", "Starred Gist", "s.kt", "val s = 1")}]",
              etag = expected,
            )
          }
        }
        path == "/gists/g_p2" ->
          sendJson(
            exchange,
            200,
            gistJson("g_p2", "Page 2 Gist", "p2.kt", "val p = 2"),
            etag = "\"g_p2-v1\"",
          )
        path == "/gists/g_star" ->
          sendJson(
            exchange,
            200,
            gistJson("g_star", "Starred Gist", "s.kt", "val s = 1"),
            etag = "\"g_star-v1\"",
          )
        path.endsWith("/star") -> {
          exchange.sendResponseHeaders(204, -1)
          exchange.close()
        }
        else -> sendJson(exchange, 200, "[]")
      }
    }

    // 1. Multi-page conditional ETag caching on page 2
    val firstPage2 = repository.fetchFromRemoteConditional(page = 2, perPage = 10).getOrThrow()
    assertFalse(firstPage2.wasNotModified)
    assertEquals(1, page2Hits.get())
    val secondPage2 = repository.fetchFromRemoteConditional(page = 2, perPage = 10).getOrThrow()
    assertTrue(secondPage2.wasNotModified)
    assertEquals(1, page2Hits.get())

    // 2. Starred gists conditional 304
    assertTrue(repository.fetchStarredGists().isSuccess)
    assertEquals(1, starredHits.get())
    assertTrue(repository.fetchStarredGists().isSuccess)
    assertEquals(1, starredHits.get())

    // 3. Auth-scoped cache key never leaks raw token and isolates users
    val url = "https://api.github.com/gists?per_page=30&page=1".toHttpUrl()
    val keyUserA = EtagCacheStore.cacheKeyFor(url, "Bearer ghp_secret_user_a")
    val keyUserB = EtagCacheStore.cacheKeyFor(url, "Bearer ghp_secret_user_b")
    assertNotEquals(keyUserA, keyUserB)
    assertFalse("Cache key must never contain raw token", keyUserA.contains("ghp_secret_user_a"))

    // 4. Logout / clearAllLocalData wipes prefs ETags, EtagCacheStore, and OkHttp disk cache
    repository.clearAllLocalData()
    assertNull(configPrefs.getGistsListEtag())
    assertNull(configPrefs.getResourceEtag("gists_starred"))
    assertNull(configPrefs.getResourceEtag("gist:g_p2"))
    assertEquals(0, httpCache.urls().asSequence().count())
  }

  @Test
  fun networkInterceptor_respectsNoStoreDirective_andDoesNotCacheSensitiveResponses() =
    runBlocking {
      val hits = AtomicInteger(0)
      handlerRef.set { exchange ->
        val count = hits.incrementAndGet()
        exchange.responseHeaders.add("Cache-Control", "no-store")
        sendJson(
          exchange,
          200,
          gistJson("g_nostore", "Hit $count", "secret.kt", "val k = $count"),
          etag = "\"ns-1\"",
        )
      }

      val first = apiService.getGist("g_nostore")
      val second = apiService.getGist("g_nostore")
      assertEquals("Hit 1", first.description)
      assertEquals("Hit 2", second.description)
      assertNull(
        "No-store response must never trigger If-None-Match from OkHttp cache",
        recordedRequests.last().ifNoneMatch,
      )
    }

  @Test
  fun syncWithGitHub_e2e_wirePatchSerializesExplicitNullDeletes_andPatchGistEndpointWorks() =
    runBlocking {
      val capturedPatchBodies = CopyOnWriteArrayList<String>()
      val remoteDescription = AtomicReference("Before")
      val remoteFilename = AtomicReference("old.kt")
      val remoteContent = AtomicReference("val v = 1")

      handlerRef.set { exchange ->
        val method = exchange.requestMethod
        val path = exchange.requestURI.rawPath
        val bodyText = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
        if (method == "PATCH") {
          capturedPatchBodies.add(bodyText)
        }
        when {
          method == "GET" && path == "/gists" ->
            sendJson(
              exchange,
              200,
              "[${gistJson("g_patch", remoteDescription.get(), remoteFilename.get(), remoteContent.get())}]",
            )
          method == "GET" && path == "/gists/g_patch" ->
            sendJson(
              exchange,
              200,
              gistJson(
                "g_patch",
                remoteDescription.get(),
                remoteFilename.get(),
                remoteContent.get(),
              ),
            )
          method == "GET" && path.endsWith("/star") -> {
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
          }
          method == "PATCH" && path == "/gists/g_patch" -> {
            remoteDescription.set("After")
            remoteFilename.set("new.kt")
            remoteContent.set("val v = 2")
            sendJson(exchange, 200, gistJson("g_patch", "After", "new.kt", "val v = 2"))
          }
          else -> sendJson(exchange, 200, "{}")
        }
      }

      // 1. Fetch initial gist from GitHub over Retrofit + Moshi into Room
      assertTrue(repository.syncWithGitHub(trigger = "MANUAL").isSuccess)
      assertEquals(listOf("old.kt"), repository.getGist("g_patch")?.gist?.syncedFilenames)

      // 2. Rename old.kt -> new.kt locally and sync -> verify wire JSON includes "old.kt":null
      repository.updateGistLocal(
        id = "g_patch",
        description = "After",
        files = listOf("new.kt" to "val v = 2"),
        isPublic = true,
        isPinned = false,
      )
      assertTrue(repository.syncWithGitHub(trigger = "MANUAL").isSuccess)
      assertEquals(1, capturedPatchBodies.size)
      val wireJson = capturedPatchBodies.single()
      assertTrue(
        "Wire PATCH must include explicit null: $wireJson",
        wireJson.contains("\"old.kt\":null"),
      )
      assertTrue("Wire PATCH must include new.kt: $wireJson", wireJson.contains("\"new.kt\""))
      assertEquals(listOf("new.kt"), repository.getGist("g_patch")?.gist?.syncedFilenames)

      // 3. Verify dedicated GistApiService.patchGist omits "public" on wire PATCH
      val retrofit =
        NetworkModule.provideRetrofit(
          okHttpClient =
            NetworkModule.provideOkHttpClient(GitHubAuthInterceptor(configPrefs), context),
          moshi = NetworkModule.provideMoshi(),
          baseUrl = "http://127.0.0.1:${server.address.port}/",
        )
      val dedicatedService = NetworkModule.provideGistApiService(retrofit)
      val patched =
        dedicatedService.patchGist(
          id = "g_patch",
          request =
            UpdateGistRequest(
              description = "Strict PATCH",
              files = linkedMapOf("new.kt" to GistFileRequest("val v = 3"), "old.kt" to null),
            ),
        )
      assertEquals("After", patched.description)
      val strictWireJson = capturedPatchBodies.last()
      assertFalse(
        "Strict PATCH payload must omit public: $strictWireJson",
        strictWireJson.contains("\"public\""),
      )
      assertTrue(strictWireJson.contains("\"old.kt\":null"))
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
      exchange.responseHeaders.add("ETag", etag)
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
