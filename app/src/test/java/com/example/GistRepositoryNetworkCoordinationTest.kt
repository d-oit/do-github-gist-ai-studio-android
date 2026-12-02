package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.api.GithubGistApi
import com.example.data.remote.model.GistCommentRequest
import com.example.data.remote.model.GistCommentResponse
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistRequest
import com.example.data.remote.model.GistResponse
import com.example.data.repository.GistRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GistRepositoryNetworkCoordinationTest {

  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeGistApi: TestFakeGithubGistApi
  private lateinit var repository: GistRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    configPrefs = ConfigPrefs(context)
    configPrefs.setGithubToken("ghp_test_token_pat_123")
    fakeGistApi = TestFakeGithubGistApi()

    repository =
      GistRepository(gistDao = db.gistDao(), githubGistApi = fakeGistApi, configPrefs = configPrefs)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun repository_initializesWithGithubGistApiAndGistDao() {
    assertNotNull(repository.gistDao)
    assertNotNull(repository.githubGistApi)
  }

  @Test
  fun createLocalDraft_savesToRoomWithoutCallingRemoteApi() = runBlocking {
    val draftId =
      repository.createLocalDraft(
        description = "Offline Only Draft",
        files = listOf("snippet.kt" to "fun hello() = 42"),
        isPublic = true,
        isPinned = false,
        tags = listOf("offline", "kotlin"),
      )

    val localGist = repository.getGist(draftId)
    assertNotNull(localGist)
    assertTrue("Local draft must have isLocalOnly = true", localGist!!.gist.isLocalOnly)
    assertEquals(0, fakeGistApi.createdGists.size)
  }

  @Test
  fun fetchFromRemote_coordinatingBetweenApiAndRoom_syncsRemoteGistsToLocalCache() = runBlocking {
    val remoteFile =
      GistFileResponse(
        filename = "remote.kt",
        type = "text/plain",
        language = "Kotlin",
        rawUrl = "https://gist.github.com/raw/remote.kt",
        size = 100,
        content = "println(\"remote\")",
      )
    val remoteGist =
      GistResponse(
        id = "remote_gist_1",
        description = "Remote Synced Gist",
        isPublic = true,
        htmlUrl = "https://gist.github.com/remote_gist_1",
        url = "https://api.github.com/gists/remote_gist_1",
        createdAt = "2026-08-01T00:00:00Z",
        updatedAt = "2026-08-01T00:00:00Z",
        nodeId = "node_1",
        files = mapOf("remote.kt" to remoteFile),
        owner = GistOwnerResponse(login = "octocat", id = 1, avatarUrl = ""),
      )
    fakeGistApi.remoteGists.add(remoteGist)

    val result = repository.fetchFromRemote()
    assertTrue(result.isSuccess)

    val cached = repository.allGists.first()
    assertEquals(1, cached.size)
    assertEquals("remote_gist_1", cached[0].gist.id)
    assertEquals("Remote Synced Gist", cached[0].gist.description)
    assertFalse(cached[0].gist.isLocalOnly)
    assertFalse(cached[0].gist.isDirty)
    assertEquals(1, cached[0].files.size)
    assertEquals("remote.kt", cached[0].files[0].filename)
  }

  @Test
  fun fetchFromRemote_preservesLocalOnlyDraftsAndDoesNotOverwriteThem() = runBlocking {
    repository.createLocalDraft(
      description = "Draft not on server",
      files = listOf("draft.kt" to "draft code"),
      isPublic = false,
      isPinned = false,
    )

    val remoteGist =
      GistResponse(
        id = "remote_server_gist",
        description = "Server Gist",
        isPublic = true,
        htmlUrl = "",
        url = "",
        createdAt = "2026-08-01T00:00:00Z",
        updatedAt = "2026-08-01T00:00:00Z",
        nodeId = "node_server",
        files = emptyMap(),
        owner = null,
      )
    fakeGistApi.remoteGists.add(remoteGist)

    repository.fetchFromRemote()

    val allGists = repository.allGists.first()
    assertEquals(2, allGists.size)
    assertTrue(allGists.any { it.gist.isLocalOnly && it.gist.description == "Draft not on server" })
    assertTrue(allGists.any { !it.gist.isLocalOnly && it.gist.id == "remote_server_gist" })
  }

  private class TestFakeGithubGistApi : GithubGistApi {
    val remoteGists = mutableListOf<GistResponse>()
    val createdGists = mutableListOf<GistRequest>()

    override suspend fun getGists(
      authHeader: String?,
      page: Int?,
      perPage: Int?,
      since: String?,
    ): List<GistResponse> = remoteGists

    override suspend fun getGistsWithResponse(
      ifNoneMatch: String?,
      authHeader: String?,
      page: Int?,
      perPage: Int?,
    ): Response<List<GistResponse>> = Response.success(remoteGists.toList())

    override suspend fun getGist(id: String, authHeader: String?): GistResponse =
      remoteGists.first {
        it.id == id
      }

    override suspend fun getGistWithResponse(
      id: String,
      ifNoneMatch: String?,
      authHeader: String?,
    ): Response<GistResponse> = Response.success(getGist(id, authHeader))

    override suspend fun getPublicGists(
      authHeader: String?,
      page: Int?,
      perPage: Int?,
      since: String?,
    ): List<GistResponse> = remoteGists.filter { it.isPublic == true }

    override suspend fun getPublicGistsWithResponse(
      ifNoneMatch: String?,
      authHeader: String?,
      page: Int?,
      perPage: Int?,
    ): Response<List<GistResponse>> = Response.success(getPublicGists(authHeader, page, perPage))

    override suspend fun getStarredGists(
      authHeader: String?,
      page: Int?,
      perPage: Int?,
      since: String?,
    ): List<GistResponse> = emptyList()

    override suspend fun getStarredGistsWithResponse(
      ifNoneMatch: String?,
      authHeader: String?,
      page: Int?,
      perPage: Int?,
    ): Response<List<GistResponse>> = Response.success(emptyList())

    override suspend fun getUserGists(
      username: String,
      authHeader: String?,
      page: Int?,
      perPage: Int?,
    ): List<GistResponse> = remoteGists

    override suspend fun getUserGistsWithResponse(
      username: String,
      ifNoneMatch: String?,
      authHeader: String?,
      page: Int?,
      perPage: Int?,
    ): Response<List<GistResponse>> =
      Response.success(getUserGists(username, authHeader, page, perPage))

    override suspend fun createGist(request: GistRequest, authHeader: String?): GistResponse {
      createdGists.add(request)
      val created =
        GistResponse(
          id = "new_remote_id",
          description = request.description,
          isPublic = request.isPublic,
          htmlUrl = "https://gist.github.com/new_remote_id",
          url = "https://api.github.com/gists/new_remote_id",
          createdAt = "2026-08-01T00:00:00Z",
          updatedAt = "2026-08-01T00:00:00Z",
          nodeId = "new_node",
          files = emptyMap(),
          owner = null,
        )
      remoteGists.add(created)
      return created
    }

    override suspend fun updateGist(
      id: String,
      request: GistRequest,
      authHeader: String?,
    ): GistResponse = getGist(id)

    override suspend fun deleteGist(id: String, authHeader: String?): Response<Unit> {
      remoteGists.removeAll { it.id == id }
      return Response.success(Unit)
    }

    override suspend fun getGistCommitsWithResponse(
      id: String,
      authHeader: String?,
      page: Int?,
      perPage: Int?,
    ): Response<List<com.example.data.remote.model.GistHistoryResponse>> =
      Response.success(getGist(id).history.orEmpty())

    override suspend fun getGistRevision(
      id: String,
      sha: String,
      authHeader: String?,
    ): GistResponse = getGist(id)

    override suspend fun starGist(id: String, authHeader: String?): Response<Unit> =
      Response.success(Unit)

    override suspend fun unstarGist(id: String, authHeader: String?): Response<Unit> =
      Response.success(Unit)

    override suspend fun checkIsStarred(id: String, authHeader: String?): Response<Unit> =
      Response.success(Unit)

    override suspend fun getAuthenticatedUser(authHeader: String?): GistOwnerResponse =
      GistOwnerResponse(login = "testuser", id = 1, avatarUrl = "")

    override suspend fun forkGist(id: String, authHeader: String?): GistResponse = getGist(id)

    override suspend fun getGistComments(
      id: String,
      authHeader: String?,
    ): List<GistCommentResponse> = emptyList()

    override suspend fun getGistCommentsWithResponse(
      id: String,
      ifNoneMatch: String?,
      authHeader: String?,
      page: Int?,
      perPage: Int?,
    ): Response<List<GistCommentResponse>> = Response.success(emptyList())

    override suspend fun createGistComment(
      id: String,
      request: GistCommentRequest,
      authHeader: String?,
    ): GistCommentResponse = GistCommentResponse(id = 1L, body = request.body)

    override suspend fun updateGistComment(
      id: String,
      commentId: Long,
      request: GistCommentRequest,
      authHeader: String?,
    ): GistCommentResponse = GistCommentResponse(id = commentId, body = request.body)

    override suspend fun deleteGistComment(
      id: String,
      commentId: Long,
      authHeader: String?,
    ): Response<Unit> = Response.success(Unit)
  }
}
