package com.example

import com.example.data.remote.api.GitHubApiService
import com.example.data.remote.model.GistCommentRequest
import com.example.data.remote.model.GistCommentResponse
import com.example.data.remote.model.GistFileResponse
import com.example.data.remote.model.GistHistoryResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistRequest
import com.example.data.remote.model.GistResponse
import java.io.IOException
import java.util.UUID
import okhttp3.Headers
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

class FakeGitHubApiService : GitHubApiService {
  var userResponse =
    GistOwnerResponse(login = "testUser", id = 12345, avatarUrl = "https://github.com/testUser.png")
  val gistsList = mutableListOf<GistResponse>()
  val publicGistsList = mutableListOf<GistResponse>()
  val userGistsMap = mutableMapOf<String, MutableList<GistResponse>>()
  var etagValue: String? = null
  var pageEtags: MutableMap<Int, String> = mutableMapOf()
  var gistEtags: MutableMap<String, String> = mutableMapOf()
  var starredEtagValue: String? = null
  var publicGistsEtag: String? = null
  val userGistsEtags: MutableMap<String, String> = mutableMapOf()
  val commentsEtags: MutableMap<String, String> = mutableMapOf()
  var lastIfNoneMatchHeader: String? = null
  var lastGistIfNoneMatchHeader: String? = null
  var lastStarredIfNoneMatchHeader: String? = null
  var lastPublicIfNoneMatchHeader: String? = null
  var lastUserIfNoneMatchHeader: String? = null
  var lastCommentsIfNoneMatchHeader: String? = null
  val gistDetailNetworkBodyCount = mutableMapOf<String, Int>()
  var lastUpdateRequest: GistRequest? = null
  var shouldFailUser = false
  var shouldFailForkWith422 = false
  var shouldThrowNetworkError = false
  var emitLinkHeaders = false
  val requestedPages = mutableListOf<Pair<Int?, Int?>>()
  val commitsMap = mutableMapOf<String, MutableList<GistHistoryResponse>>()
  val revisionsMap = mutableMapOf<Pair<String, String>, GistResponse>()
  val revisionFetchCounts = mutableMapOf<Pair<String, String>, Int>()
  var emitCommitsLinkHeaders = false

  override suspend fun getGists(page: Int?, perPage: Int?): List<GistResponse> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    val safePage = (page ?: 1).coerceAtLeast(1)
    val safePerPage = (perPage ?: 30).coerceAtLeast(1)
    val startIndex = (safePage - 1) * safePerPage
    if (startIndex >= gistsList.size) return emptyList()
    return gistsList.subList(startIndex, minOf(startIndex + safePerPage, gistsList.size)).toList()
  }

  override suspend fun getGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    requestedPages.add(page to perPage)
    lastIfNoneMatchHeader = ifNoneMatch
    val effectivePage = (page ?: 1).coerceAtLeast(1)
    val effectivePerPage = (perPage ?: 30).coerceAtLeast(1)
    val currentEtag = pageEtags[effectivePage] ?: if (effectivePage == 1) etagValue else null
    if (currentEtag != null && ifNoneMatch == currentEtag) {
      val raw304 =
        okhttp3.Response.Builder()
          .code(304)
          .message("Not Modified")
          .protocol(Protocol.HTTP_1_1)
          .request(Request.Builder().url("https://api.github.com/gists").build())
          .header("ETag", currentEtag)
          .build()
      return Response.error("".toResponseBody(null), raw304)
    }
    val pageItems = getGists(page, perPage)
    val headersBuilder = Headers.Builder()
    if (currentEtag != null) {
      headersBuilder.add("ETag", currentEtag)
    }
    if (emitLinkHeaders && gistsList.isNotEmpty()) {
      val totalPages = ((gistsList.size + effectivePerPage - 1) / effectivePerPage).coerceAtLeast(1)
      val links = mutableListOf<String>()
      if (effectivePage < totalPages) {
        links.add(
          "<https://api.github.com/gists?page=${effectivePage + 1}&per_page=$effectivePerPage>; rel=\"next\"",
        )
        links.add(
          "<https://api.github.com/gists?page=$totalPages&per_page=$effectivePerPage>; rel=\"last\"",
        )
      }
      if (effectivePage > 1) {
        links.add(
          "<https://api.github.com/gists?page=${effectivePage - 1}&per_page=$effectivePerPage>; rel=\"prev\"",
        )
        links.add("<https://api.github.com/gists?page=1&per_page=$effectivePerPage>; rel=\"first\"")
      }
      if (links.isNotEmpty()) {
        headersBuilder.add("Link", links.joinToString(", "))
      }
    }
    val headers = headersBuilder.build()
    return if (headers.size > 0) {
      Response.success(pageItems, headers)
    } else {
      Response.success(pageItems)
    }
  }

  override suspend fun getPublicGists(page: Int?, perPage: Int?): List<GistResponse> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    return slicePage(publicGistsList, page, perPage)
  }

  override suspend fun getPublicGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    lastPublicIfNoneMatchHeader = ifNoneMatch
    val currentEtag = publicGistsEtag
    if (currentEtag != null && ifNoneMatch == currentEtag) {
      val raw304 =
        okhttp3.Response.Builder()
          .code(304)
          .message("Not Modified")
          .protocol(Protocol.HTTP_1_1)
          .request(Request.Builder().url("https://api.github.com/gists/public").build())
          .header("ETag", currentEtag)
          .build()
      return Response.error("".toResponseBody(null), raw304)
    }
    val items = slicePage(publicGistsList, page, perPage)
    return if (currentEtag != null) {
      Response.success(items, Headers.headersOf("ETag", currentEtag))
    } else {
      Response.success(items)
    }
  }

  override suspend fun getUserGists(
    username: String,
    page: Int?,
    perPage: Int?,
  ): List<GistResponse> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    return slicePage(userGistsMap[username].orEmpty(), page, perPage)
  }

  override suspend fun getUserGistsWithResponse(
    username: String,
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    lastUserIfNoneMatchHeader = ifNoneMatch
    val currentEtag = userGistsEtags[username]
    if (currentEtag != null && ifNoneMatch == currentEtag) {
      val raw304 =
        okhttp3.Response.Builder()
          .code(304)
          .message("Not Modified")
          .protocol(Protocol.HTTP_1_1)
          .request(Request.Builder().url("https://api.github.com/users/$username/gists").build())
          .header("ETag", currentEtag)
          .build()
      return Response.error("".toResponseBody(null), raw304)
    }
    val items = slicePage(userGistsMap[username].orEmpty(), page, perPage)
    return if (currentEtag != null) {
      Response.success(items, Headers.headersOf("ETag", currentEtag))
    } else {
      Response.success(items)
    }
  }

  private fun slicePage(source: List<GistResponse>, page: Int?, perPage: Int?): List<GistResponse> {
    val safePage = (page ?: 1).coerceAtLeast(1)
    val safePerPage = (perPage ?: 30).coerceAtLeast(1)
    val startIndex = (safePage - 1) * safePerPage
    if (startIndex >= source.size) return emptyList()
    return source.subList(startIndex, minOf(startIndex + safePerPage, source.size)).toList()
  }

  override suspend fun getGist(id: String): GistResponse {
    return gistsList.find { it.id == id }
      ?: publicGistsList.find { it.id == id }
      ?: userGistsMap.values.flatten().find { it.id == id }
      ?: throw Exception("Gist Not Found")
  }

  override suspend fun getGistWithResponse(
    id: String,
    ifNoneMatch: String?,
  ): Response<GistResponse> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    lastGistIfNoneMatchHeader = ifNoneMatch
    val currentEtag = gistEtags[id]
    if (currentEtag != null && ifNoneMatch == currentEtag) {
      val raw304 =
        okhttp3.Response.Builder()
          .code(304)
          .message("Not Modified")
          .protocol(Protocol.HTTP_1_1)
          .request(Request.Builder().url("https://api.github.com/gists/$id").build())
          .header("ETag", currentEtag)
          .build()
      return Response.error("".toResponseBody(null), raw304)
    }
    val gist = getGist(id)
    gistDetailNetworkBodyCount[id] = (gistDetailNetworkBodyCount[id] ?: 0) + 1
    return if (currentEtag != null) {
      Response.success(gist, Headers.headersOf("ETag", currentEtag))
    } else {
      Response.success(gist)
    }
  }

  override suspend fun getGistCommitsWithResponse(
    id: String,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistHistoryResponse>> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    val allCommits = commitsMap[id]?.toList() ?: getGist(id).history.orEmpty()
    val effectivePage = (page ?: 1).coerceAtLeast(1)
    val effectivePerPage = (perPage ?: 30).coerceAtLeast(1)
    val startIndex = (effectivePage - 1) * effectivePerPage
    val pageItems =
      if (startIndex >= allCommits.size) emptyList()
      else allCommits.subList(startIndex, minOf(startIndex + effectivePerPage, allCommits.size))
    if (!emitCommitsLinkHeaders || allCommits.isEmpty()) {
      return Response.success(pageItems)
    }
    val totalPages = ((allCommits.size + effectivePerPage - 1) / effectivePerPage).coerceAtLeast(1)
    val links = mutableListOf<String>()
    if (effectivePage < totalPages) {
      links.add(
        "<https://api.github.com/gists/$id/commits?page=${effectivePage + 1}&per_page=$effectivePerPage>; rel=\"next\"",
      )
      links.add(
        "<https://api.github.com/gists/$id/commits?page=$totalPages&per_page=$effectivePerPage>; rel=\"last\"",
      )
    }
    if (effectivePage > 1) {
      links.add(
        "<https://api.github.com/gists/$id/commits?page=${effectivePage - 1}&per_page=$effectivePerPage>; rel=\"prev\"",
      )
    }
    return if (links.isNotEmpty()) {
      Response.success(pageItems, Headers.headersOf("Link", links.joinToString(", ")))
    } else {
      Response.success(pageItems)
    }
  }

  override suspend fun getGistRevision(id: String, sha: String): GistResponse {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    val key = id to sha
    revisionFetchCounts[key] = (revisionFetchCounts[key] ?: 0) + 1
    return revisionsMap[key] ?: getGist(id)
  }

  override suspend fun getAuthenticatedUser(): GistOwnerResponse {
    if (shouldFailUser) throw Exception("Unauthorized")
    return userResponse
  }

  override suspend fun createGist(request: GistRequest): GistResponse {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    val newGist =
      GistResponse(
        id = UUID.randomUUID().toString(),
        description = request.description,
        htmlUrl = "https://gist.github.com/testUser/some_id",
        url = "https://api.github.com/gists/some_id",
        createdAt = "2026-07-09T09:00:00Z",
        updatedAt = "2026-07-09T09:00:00Z",
        nodeId = "node_id",
        isPublic = request.isPublic,
        owner = userResponse,
        files =
          request.files
            .filterValues { it != null }
            .mapValues { (name, fileReq) ->
              GistFileResponse(
                filename = name,
                type = "text/plain",
                language = "Kotlin",
                rawUrl = "https://gist.github.com/raw/some_id",
                size = fileReq?.content?.length?.toLong() ?: 0L,
                content = fileReq?.content,
              )
            },
      )
    gistsList.add(newGist)
    return newGist
  }

  override suspend fun updateGist(id: String, request: GistRequest): GistResponse {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    lastUpdateRequest = request
    val updatedGist =
      GistResponse(
        id = id,
        description = request.description,
        htmlUrl = "https://gist.github.com/testUser/$id",
        url = "https://api.github.com/gists/$id",
        createdAt = "2026-07-09T09:00:00Z",
        updatedAt = "2026-07-09T09:00:00Z",
        nodeId = "node_id",
        isPublic = request.isPublic,
        owner = userResponse,
        files =
          request.files
            .filterValues { it != null }
            .mapValues { (name, fileReq) ->
              GistFileResponse(
                filename = name,
                type = "text/plain",
                language = "Kotlin",
                rawUrl = "https://gist.github.com/raw/$id",
                size = fileReq?.content?.length?.toLong() ?: 0L,
                content = fileReq?.content,
              )
            },
      )
    gistsList.removeAll { it.id == id }
    gistsList.add(updatedGist)
    return updatedGist
  }

  override suspend fun deleteGist(id: String): Response<Unit> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    gistsList.removeAll { it.id == id }
    return Response.success(Unit)
  }

  val starredGistIds = mutableSetOf<String>()

  override suspend fun checkIsStarred(id: String): Response<Unit> {
    return if (starredGistIds.contains(id)) {
      Response.success(204, Unit)
    } else {
      Response.error(404, "".toResponseBody(null))
    }
  }

  override suspend fun starGist(id: String): Response<Unit> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    starredGistIds.add(id)
    return Response.success(204, Unit)
  }

  override suspend fun unstarGist(id: String): Response<Unit> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    starredGistIds.remove(id)
    return Response.success(204, Unit)
  }

  override suspend fun getStarredGists(page: Int?, perPage: Int?): List<GistResponse> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    return gistsList.filter { starredGistIds.contains(it.id) }
  }

  override suspend fun getStarredGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> {
    if (shouldThrowNetworkError) throw IOException("Network unavailable")
    lastStarredIfNoneMatchHeader = ifNoneMatch
    val currentEtag = starredEtagValue
    if (currentEtag != null && ifNoneMatch == currentEtag) {
      val raw304 =
        okhttp3.Response.Builder()
          .code(304)
          .message("Not Modified")
          .protocol(Protocol.HTTP_1_1)
          .request(Request.Builder().url("https://api.github.com/gists/starred").build())
          .header("ETag", currentEtag)
          .build()
      return Response.error("".toResponseBody(null), raw304)
    }
    val starred = getStarredGists(page, perPage)
    return if (currentEtag != null) {
      Response.success(starred, Headers.headersOf("ETag", currentEtag))
    } else {
      Response.success(starred)
    }
  }

  override suspend fun forkGist(id: String): GistResponse {
    if (shouldFailForkWith422) {
      throw retrofit2.HttpException(
        Response.error<Any>(
          422,
          "{\"message\": \"Validation Failed\", \"errors\": [{\"message\": \"You cannot fork your own gist.\"}]}"
            .toResponseBody(null),
        ),
      )
    }
    val original = getGist(id)
    val newId = "fork_" + UUID.randomUUID().toString()
    val forked =
      original.copy(
        id = newId,
        htmlUrl = "https://gist.github.com/testUser/$newId",
        url = "https://api.github.com/gists/$newId",
      )
    gistsList.add(forked)
    return forked
  }

  val commentsMap = mutableMapOf<String, MutableList<GistCommentResponse>>()

  override suspend fun getGistComments(id: String): List<GistCommentResponse> {
    if (shouldThrowNetworkError) throw IOException("Network error")
    return commentsMap[id]?.toList() ?: emptyList()
  }

  override suspend fun getGistCommentsWithResponse(
    id: String,
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistCommentResponse>> {
    if (shouldThrowNetworkError) throw IOException("Network error")
    lastCommentsIfNoneMatchHeader = ifNoneMatch
    val currentEtag = commentsEtags[id]
    if (currentEtag != null && ifNoneMatch == currentEtag) {
      val raw304 =
        okhttp3.Response.Builder()
          .code(304)
          .message("Not Modified")
          .protocol(Protocol.HTTP_1_1)
          .request(Request.Builder().url("https://api.github.com/gists/$id/comments").build())
          .header("ETag", currentEtag)
          .build()
      return Response.error("".toResponseBody(null), raw304)
    }
    val comments = commentsMap[id]?.toList() ?: emptyList()
    return if (currentEtag != null) {
      Response.success(comments, Headers.headersOf("ETag", currentEtag))
    } else {
      Response.success(comments)
    }
  }

  override suspend fun createGistComment(
    id: String,
    request: GistCommentRequest,
  ): GistCommentResponse {
    if (shouldThrowNetworkError) throw IOException("Network error")
    val comment =
      GistCommentResponse(
        id = System.currentTimeMillis(),
        nodeId = "comment_node",
        url = "https://api.github.com/gists/$id/comments/1",
        body = request.body,
        user = userResponse,
        createdAt = "2026-09-29T12:00:00Z",
        updatedAt = "2026-09-29T12:00:00Z",
      )
    commentsMap.getOrPut(id) { mutableListOf() }.add(comment)
    return comment
  }

  override suspend fun updateGistComment(
    id: String,
    commentId: Long,
    request: GistCommentRequest,
  ): GistCommentResponse {
    if (shouldThrowNetworkError) throw IOException("Network error")
    val list = commentsMap.getOrPut(id) { mutableListOf() }
    val index = list.indexOfFirst { it.id == commentId }
    val updated =
      if (index >= 0) {
        list[index].copy(body = request.body, updatedAt = "2026-09-30T12:00:00Z")
      } else {
        GistCommentResponse(
          id = commentId,
          nodeId = "comment_node",
          url = "https://api.github.com/gists/$id/comments/$commentId",
          body = request.body,
          user = userResponse,
          createdAt = "2026-09-29T12:00:00Z",
          updatedAt = "2026-09-30T12:00:00Z",
        )
      }
    if (index >= 0) list[index] = updated else list.add(updated)
    return updated
  }

  override suspend fun deleteGistComment(id: String, commentId: Long): Response<Unit> {
    if (shouldThrowNetworkError) throw IOException("Network error")
    commentsMap[id]?.removeAll { it.id == commentId }
    return Response.success(204, Unit)
  }
}
