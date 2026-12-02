package com.example.data.remote.api

import com.example.data.remote.model.GistCommentRequest
import com.example.data.remote.model.GistCommentResponse
import com.example.data.remote.model.GistHistoryResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistRequest
import com.example.data.remote.model.GistResponse
import retrofit2.Response

/** Adapter converting a [GithubGistApi] instance into a [GitHubApiService]. */
class GithubGistApiAdapter(val gistApi: GithubGistApi) : GitHubApiService {

  override suspend fun getGists(page: Int?, perPage: Int?): List<GistResponse> =
    gistApi.getGists(page = page, perPage = perPage)

  override suspend fun getGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    gistApi.getGistsWithResponse(ifNoneMatch = ifNoneMatch, page = page, perPage = perPage)

  override suspend fun getPublicGists(page: Int?, perPage: Int?): List<GistResponse> =
    gistApi.getPublicGists(page = page, perPage = perPage)

  override suspend fun getPublicGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    gistApi.getPublicGistsWithResponse(ifNoneMatch = ifNoneMatch, page = page, perPage = perPage)

  override suspend fun getUserGists(
    username: String,
    page: Int?,
    perPage: Int?,
  ): List<GistResponse> = gistApi.getUserGists(username = username, page = page, perPage = perPage)

  override suspend fun getUserGistsWithResponse(
    username: String,
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    gistApi.getUserGistsWithResponse(
      username = username,
      ifNoneMatch = ifNoneMatch,
      page = page,
      perPage = perPage,
    )

  override suspend fun getGist(id: String): GistResponse = gistApi.getGist(id = id)

  override suspend fun getGistWithResponse(
    id: String,
    ifNoneMatch: String?,
  ): Response<GistResponse> = gistApi.getGistWithResponse(id = id, ifNoneMatch = ifNoneMatch)

  override suspend fun getAuthenticatedUser(): GistOwnerResponse = gistApi.getAuthenticatedUser()

  override suspend fun createGist(request: GistRequest): GistResponse =
    gistApi.createGist(request = request)

  override suspend fun updateGist(id: String, request: GistRequest): GistResponse =
    gistApi.updateGist(id = id, request = request)

  override suspend fun getGistCommitsWithResponse(
    id: String,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistHistoryResponse>> =
    gistApi.getGistCommitsWithResponse(id = id, page = page, perPage = perPage)

  override suspend fun getGistRevision(id: String, sha: String): GistResponse =
    gistApi.getGistRevision(id = id, sha = sha)

  override suspend fun deleteGist(id: String): Response<Unit> = gistApi.deleteGist(id = id)

  override suspend fun checkIsStarred(id: String): Response<Unit> = gistApi.checkIsStarred(id = id)

  override suspend fun getStarredGists(page: Int?, perPage: Int?): List<GistResponse> =
    gistApi.getStarredGists(page = page, perPage = perPage)

  override suspend fun getStarredGistsWithResponse(
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    gistApi.getStarredGistsWithResponse(ifNoneMatch = ifNoneMatch, page = page, perPage = perPage)

  override suspend fun starGist(id: String): Response<Unit> = gistApi.starGist(id = id)

  override suspend fun unstarGist(id: String): Response<Unit> = gistApi.unstarGist(id = id)

  override suspend fun forkGist(id: String): GistResponse = gistApi.forkGist(id = id)

  override suspend fun getGistComments(id: String): List<GistCommentResponse> =
    gistApi.getGistComments(id = id)

  override suspend fun getGistCommentsWithResponse(
    id: String,
    ifNoneMatch: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistCommentResponse>> =
    gistApi.getGistCommentsWithResponse(
      id = id,
      ifNoneMatch = ifNoneMatch,
      page = page,
      perPage = perPage,
    )

  override suspend fun createGistComment(
    id: String,
    request: GistCommentRequest,
  ): GistCommentResponse = gistApi.createGistComment(id = id, request = request)

  override suspend fun updateGistComment(
    id: String,
    commentId: Long,
    request: GistCommentRequest,
  ): GistCommentResponse =
    gistApi.updateGistComment(id = id, commentId = commentId, request = request)

  override suspend fun deleteGistComment(id: String, commentId: Long): Response<Unit> =
    gistApi.deleteGistComment(id = id, commentId = commentId)
}

/** Adapter converting a [GitHubApiService] instance into a [GithubGistApi]. */
class GitHubApiServiceToGistApiAdapter(private val apiService: GitHubApiService) : GithubGistApi {

  override suspend fun getGists(
    authHeader: String?,
    page: Int?,
    perPage: Int?,
    since: String?,
  ): List<GistResponse> = apiService.getGists(page = page, perPage = perPage)

  override suspend fun getGistsWithResponse(
    ifNoneMatch: String?,
    authHeader: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    apiService.getGistsWithResponse(ifNoneMatch = ifNoneMatch, page = page, perPage = perPage)

  override suspend fun getGist(id: String, authHeader: String?): GistResponse =
    apiService.getGist(id = id)

  override suspend fun getGistWithResponse(
    id: String,
    ifNoneMatch: String?,
    authHeader: String?,
  ): Response<GistResponse> = apiService.getGistWithResponse(id = id, ifNoneMatch = ifNoneMatch)

  override suspend fun getPublicGists(
    authHeader: String?,
    page: Int?,
    perPage: Int?,
    since: String?,
  ): List<GistResponse> = apiService.getPublicGists(page = page, perPage = perPage)

  override suspend fun getPublicGistsWithResponse(
    ifNoneMatch: String?,
    authHeader: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    apiService.getPublicGistsWithResponse(ifNoneMatch = ifNoneMatch, page = page, perPage = perPage)

  override suspend fun getStarredGists(
    authHeader: String?,
    page: Int?,
    perPage: Int?,
    since: String?,
  ): List<GistResponse> = apiService.getStarredGists(page = page, perPage = perPage)

  override suspend fun getStarredGistsWithResponse(
    ifNoneMatch: String?,
    authHeader: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    apiService.getStarredGistsWithResponse(
      ifNoneMatch = ifNoneMatch,
      page = page,
      perPage = perPage,
    )

  override suspend fun getUserGists(
    username: String,
    authHeader: String?,
    page: Int?,
    perPage: Int?,
  ): List<GistResponse> =
    apiService.getUserGists(username = username, page = page, perPage = perPage)

  override suspend fun getUserGistsWithResponse(
    username: String,
    ifNoneMatch: String?,
    authHeader: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistResponse>> =
    apiService.getUserGistsWithResponse(
      username = username,
      ifNoneMatch = ifNoneMatch,
      page = page,
      perPage = perPage,
    )

  override suspend fun createGist(request: GistRequest, authHeader: String?): GistResponse =
    apiService.createGist(request = request)

  override suspend fun updateGist(
    id: String,
    request: GistRequest,
    authHeader: String?,
  ): GistResponse = apiService.updateGist(id = id, request = request)

  override suspend fun deleteGist(id: String, authHeader: String?): Response<Unit> =
    apiService.deleteGist(id = id)

  override suspend fun getGistCommitsWithResponse(
    id: String,
    authHeader: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistHistoryResponse>> =
    apiService.getGistCommitsWithResponse(id = id, page = page, perPage = perPage)

  override suspend fun getGistRevision(id: String, sha: String, authHeader: String?): GistResponse =
    apiService.getGistRevision(id = id, sha = sha)

  override suspend fun starGist(id: String, authHeader: String?): Response<Unit> =
    apiService.starGist(id = id)

  override suspend fun unstarGist(id: String, authHeader: String?): Response<Unit> =
    apiService.unstarGist(id = id)

  override suspend fun checkIsStarred(id: String, authHeader: String?): Response<Unit> =
    apiService.checkIsStarred(id = id)

  override suspend fun getAuthenticatedUser(authHeader: String?): GistOwnerResponse =
    apiService.getAuthenticatedUser()

  override suspend fun forkGist(id: String, authHeader: String?): GistResponse =
    apiService.forkGist(id = id)

  override suspend fun getGistComments(id: String, authHeader: String?): List<GistCommentResponse> =
    apiService.getGistComments(id = id)

  override suspend fun getGistCommentsWithResponse(
    id: String,
    ifNoneMatch: String?,
    authHeader: String?,
    page: Int?,
    perPage: Int?,
  ): Response<List<GistCommentResponse>> =
    apiService.getGistCommentsWithResponse(
      id = id,
      ifNoneMatch = ifNoneMatch,
      page = page,
      perPage = perPage,
    )

  override suspend fun createGistComment(
    id: String,
    request: GistCommentRequest,
    authHeader: String?,
  ): GistCommentResponse = apiService.createGistComment(id = id, request = request)

  override suspend fun updateGistComment(
    id: String,
    commentId: Long,
    request: GistCommentRequest,
    authHeader: String?,
  ): GistCommentResponse =
    apiService.updateGistComment(id = id, commentId = commentId, request = request)

  override suspend fun deleteGistComment(
    id: String,
    commentId: Long,
    authHeader: String?,
  ): Response<Unit> = apiService.deleteGistComment(id = id, commentId = commentId)
}
