package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.model.GistFileRequest
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistRequest
import com.example.data.remote.model.GistRequestAdapterFactory
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import com.example.data.repository.fetchFromRemoteConditional
import com.example.data.repository.saveResponseToDb
import com.example.data.repository.syncWithGitHub
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class GistSyncFileDiffAndEtagTest {

  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApi: FakeGitHubApiService
  private lateinit var repository: GistRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    configPrefs = ConfigPrefs(context)
    configPrefs.clear()
    configPrefs.setGithubToken("ghp_etag_and_diff_token")
    fakeApi = FakeGitHubApiService()
    repository =
      GistRepository(
        gistDao = db.gistDao(),
        apiService = fakeApi,
        configPrefs = configPrefs,
        contentEncryptor = GistContentEncryptor(context),
        syncHistoryDao = db.syncHistoryDao(),
      )
  }

  @After
  fun tearDown() {
    db.close()
    configPrefs.clear()
  }

  @Test
  fun gistRequestAdapter_serializesExplicitNullForDeletedOrRenamedFiles() {
    val moshi =
      Moshi.Builder().add(GistRequestAdapterFactory()).add(KotlinJsonAdapterFactory()).build()
    val adapter = moshi.adapter(GistRequest::class.java)

    val payload =
      GistRequest(
        description = "Rename file",
        isPublic = true,
        files =
          linkedMapOf(
            "new_name.kt" to GistFileRequest(content = "fun main() {}"),
            "old_name.kt" to null,
          ),
      )

    val json = adapter.toJson(payload)
    assertTrue(
      "JSON must contain explicit null for old_name.kt: $json",
      json.contains("\"old_name.kt\":null"),
    )
    assertTrue("JSON must contain new_name.kt content: $json", json.contains("\"new_name.kt\""))

    val parsed = adapter.fromJson(json)
    assertNotNull(parsed)
    assertTrue(parsed!!.files.containsKey("old_name.kt"))
    assertNull(parsed.files["old_name.kt"])
    assertEquals("fun main() {}", parsed.files["new_name.kt"]?.content)
  }

  @Test
  fun syncWithGitHub_sendsNullForRenamedAndRemovedFiles() = runBlocking {
    val gistId = "gist_rename_diff_1"
    val remote =
      GistResponse(
        id = gistId,
        description = "Initial multi-file gist",
        htmlUrl = "https://gist.github.com/testUser/$gistId",
        url = "https://api.github.com/gists/$gistId",
        createdAt = "2026-08-01T10:00:00Z",
        updatedAt = "2026-08-01T10:00:00Z",
        nodeId = "node_diff",
        isPublic = true,
        owner = GistOwnerResponse("testUser", 12345, ""),
        files =
          mapOf(
            "legacy.kt" to
              GistFileResponse(
                filename = "legacy.kt",
                type = "text/plain",
                language = "Kotlin",
                rawUrl = "",
                size = 10L,
                content = "val a = 1",
              ),
            "obsolete.txt" to
              GistFileResponse(
                filename = "obsolete.txt",
                type = "text/plain",
                language = "Text",
                rawUrl = "",
                size = 8L,
                content = "remove me",
              ),
          ),
      )
    fakeApi.gistsList.add(remote)
    repository.saveResponseToDb(remote, isPinned = false, isLocalOnly = false, isDirty = false)

    // Rename legacy.kt -> modern.kt and delete obsolete.txt
    repository.updateGistLocal(
      id = gistId,
      description = "Updated multi-file gist",
      files = listOf("modern.kt" to "val a = 2"),
      isPublic = true,
      isPinned = false,
    )

    val syncResult = repository.syncWithGitHub(trigger = "MANUAL")
    assertTrue(syncResult.isSuccess)

    val patchRequest = fakeApi.lastUpdateRequest
    assertNotNull(patchRequest)
    assertEquals("val a = 2", patchRequest!!.files["modern.kt"]?.content)
    assertTrue(
      "PATCH must explicitly include legacy.kt",
      patchRequest.files.containsKey("legacy.kt"),
    )
    assertNull("legacy.kt must be null in PATCH", patchRequest.files["legacy.kt"])
    assertTrue(
      "PATCH must explicitly include obsolete.txt",
      patchRequest.files.containsKey("obsolete.txt"),
    )
    assertNull("obsolete.txt must be null in PATCH", patchRequest.files["obsolete.txt"])

    val updatedLocal = repository.getGist(gistId)
    assertNotNull(updatedLocal)
    assertEquals(listOf("modern.kt"), updatedLocal!!.gist.syncedFilenames)
  }

  @Test
  fun fetchFromRemoteConditional_cachesEtag_handles304_andPaginatesPage2() = runBlocking {
    fakeApi.etagValue = "W/\"etag-v1\""
    fakeApi.gistsList.addAll(
      listOf(
        sampleGist("gist_page1_a", "Page 1 A"),
        sampleGist("gist_page1_b", "Page 1 B"),
        sampleGist("gist_page2_c", "Page 2 C"),
      ),
    )

    // 1. First fetch of page 1 (perPage = 2) stores ETag and persists 2 items
    val first = repository.fetchFromRemoteConditional(page = 1, perPage = 2).getOrThrow()
    assertFalse(first.wasNotModified)
    assertEquals(2, first.fetchedCount)
    assertTrue(first.hasMorePages)
    assertEquals("W/\"etag-v1\"", configPrefs.getGistsListEtag())

    // 2. Second fetch sends If-None-Match and short-circuits on 304 Not Modified
    val second = repository.fetchFromRemoteConditional(page = 1, perPage = 2).getOrThrow()
    assertTrue(second.wasNotModified)
    assertEquals(0, second.fetchedCount)
    assertEquals("W/\"etag-v1\"", fakeApi.lastIfNoneMatchHeader)

    // 3. Page 2 does not send page-1 ETag and merges the 3rd gist into Room
    val page2 = repository.fetchFromRemoteConditional(page = 2, perPage = 2).getOrThrow()
    assertFalse(page2.wasNotModified)
    assertEquals(1, page2.fetchedCount)
    assertFalse(page2.hasMorePages)
    assertNull(fakeApi.lastIfNoneMatchHeader)
    assertNotNull(repository.getGist("gist_page2_c"))
  }

  private fun sampleGist(id: String, description: String): GistResponse =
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
}
