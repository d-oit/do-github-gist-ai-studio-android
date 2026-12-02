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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import okhttp3.ResponseBody
import retrofit2.Response

class OfflineSimulatingGitHubApiService : GitHubApiService {
  var isOffline = false
  val gistsList = mutableListOf<GistResponse>()
  val defaultOwner =
    GistOwnerResponse(login = "testUser", id = 12345, avatarUrl = "https://github.com/testUser.png")

  private fun checkOffline() {
    if (isOffline) {
      throw IOException("No internet connection - Failed to connect to api.github.com")
    }
  }

  override suspend fun getGists(page: Int?, perPage: Int?): List<GistResponse> {
    checkOffline()
    return gistsList
  }

  override suspend fun getGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> {
    checkOffline()
    return Response.success(gistsList.toList())
  }

  override suspend fun getPublicGists(page: Int?, perPage: Int?): List<GistResponse> {
    checkOffline()
    return gistsList.filter { it.isPublic == true }
  }

  override suspend fun getPublicGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> = Response.success(getPublicGists(page, perPage))

  override suspend fun getUserGists(
    username: String,
    page: Int?,
    perPage: Int?,
  ): List<GistResponse> {
    checkOffline()
    return gistsList.filter { it.owner?.login.equals(username, ignoreCase = true) }
  }

  override suspend fun getUserGistsWithResponse(
    username: String,
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> = Response.success(getUserGists(username, page, perPage))

  override suspend fun getGist(id: String): GistResponse {
    checkOffline()
    return gistsList.find { it.id == id } ?: throw Exception("Gist Not Found")
  }

  override suspend fun getGistWithResponse(
    id: String,
    ifNoneMatch: String?,
  ): Response<GistResponse> {
    return Response.success(getGist(id))
  }

  override suspend fun getGistCommitsWithResponse(
    id: String,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistHistoryResponse>> {
    checkOffline()
    return Response.success(getGist(id).history.orEmpty())
  }

  override suspend fun getGistRevision(id: String, sha: String): GistResponse {
    checkOffline()
    return getGist(id)
  }

  override suspend fun getAuthenticatedUser(): GistOwnerResponse {
    checkOffline()
    return defaultOwner
  }

  override suspend fun createGist(request: GistRequest): GistResponse {
    checkOffline()
    val newGist =
      GistResponse(
        id = UUID.randomUUID().toString(),
        description = request.description,
        htmlUrl = "https://gist.github.com/testUser/remote_" + UUID.randomUUID().toString(),
        url = "https://api.github.com/gists/remote_" + UUID.randomUUID().toString(),
        createdAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()),
        updatedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()),
        nodeId = "node_" + UUID.randomUUID().toString(),
        isPublic = request.isPublic,
        owner = defaultOwner,
        files =
          request.files.mapValues { (name, fileReq) ->
            GistFileResponse(
              filename = name,
              type = "text/plain",
              language = "Kotlin",
              rawUrl = "https://gist.github.com/raw/remote_gist/" + name,
              size = fileReq?.content?.length?.toLong() ?: 0L,
              content = fileReq?.content,
            )
          },
      )
    gistsList.add(newGist)
    return newGist
  }

  override suspend fun updateGist(id: String, request: GistRequest): GistResponse {
    checkOffline()
    val updatedGist =
      GistResponse(
        id = id,
        description = request.description,
        htmlUrl = "https://gist.github.com/testUser/$id",
        url = "https://api.github.com/gists/$id",
        createdAt = "2026-07-09T09:00:00Z",
        updatedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()),
        nodeId = "node_id",
        isPublic = request.isPublic,
        owner = defaultOwner,
        files =
          request.files.mapValues { (name, fileReq) ->
            GistFileResponse(
              filename = name,
              type = "text/plain",
              language = "Kotlin",
              rawUrl = "https://gist.github.com/raw/$id/$name",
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
    checkOffline()
    gistsList.removeAll { it.id == id }
    return Response.success(Unit)
  }

  val starredGistIds = mutableSetOf<String>()

  override suspend fun checkIsStarred(id: String): Response<Unit> {
    checkOffline()
    return if (starredGistIds.contains(id)) {
      Response.success(204, Unit)
    } else {
      Response.error(404, ResponseBody.create(null, ""))
    }
  }

  override suspend fun starGist(id: String): Response<Unit> {
    checkOffline()
    starredGistIds.add(id)
    return Response.success(204, Unit)
  }

  override suspend fun unstarGist(id: String): Response<Unit> {
    checkOffline()
    starredGistIds.remove(id)
    return Response.success(204, Unit)
  }

  override suspend fun getStarredGists(page: Int?, perPage: Int?): List<GistResponse> {
    checkOffline()
    return gistsList.filter { starredGistIds.contains(it.id) }
  }

  override suspend fun getStarredGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> {
    return Response.success(getStarredGists(page, perPage))
  }

  override suspend fun forkGist(id: String): GistResponse {
    checkOffline()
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
    checkOffline()
    return commentsMap[id] ?: emptyList()
  }

  override suspend fun getGistCommentsWithResponse(
    id: String,
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistCommentResponse>> = Response.success(getGistComments(id))

  override suspend fun createGistComment(
    id: String,
    request: GistCommentRequest,
  ): GistCommentResponse {
    checkOffline()
    val comment =
      GistCommentResponse(
        id = System.currentTimeMillis(),
        nodeId = "comment_node",
        url = "https://api.github.com/gists/$id/comments/1",
        body = request.body,
        user = defaultOwner,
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
    checkOffline()
    val list = commentsMap.getOrPut(id) { mutableListOf() }
    val idx = list.indexOfFirst { it.id == commentId }
    val updated =
      if (idx >= 0) list[idx].copy(body = request.body)
      else
        GistCommentResponse(
          id = commentId,
          nodeId = "comment_node",
          url = "https://api.github.com/gists/$id/comments/$commentId",
          body = request.body,
          user = defaultOwner,
          createdAt = "2026-09-29T12:00:00Z",
          updatedAt = "2026-09-30T12:00:00Z",
        )
    if (idx >= 0) list[idx] = updated else list.add(updated)
    return updated
  }

  override suspend fun deleteGistComment(id: String, commentId: Long): Response<Unit> {
    checkOffline()
    commentsMap[id]?.removeAll { it.id == commentId }
    return Response.success(204, Unit)
  }
}
