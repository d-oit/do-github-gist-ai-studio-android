package com.example.data.remote.api

import com.example.data.remote.model.GistCommentRequest
import com.example.data.remote.model.GistCommentResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistRequest
import com.example.data.remote.model.GistResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit service interface defining the GitHub Gist API v3 endpoints.
 *
 * Supports fetching, creating, updating, and deleting GitHub Gists. Authentication can be supplied
 * directly via the GITHUB_PAT token using the optional [authHeader] parameter (e.g. "Bearer
 * <token>" or "token <token>") or automatically injected on all requests by
 * [com.example.data.remote.interceptor.GitHubAuthInterceptor].
 */
interface GithubGistApi {

  /** Fetch gists for the authenticated user, or public gists if unauthenticated. */
  @GET("gists")
  suspend fun getGists(
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
    @Query("since") since: String? = null,
  ): List<GistResponse>

  /** Fetch gists with raw HTTP response headers for conditional ETag caching. */
  @GET("gists")
  suspend fun getGistsWithResponse(
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  /** Fetch a single gist by its unique [id]. */
  @GET("gists/{id}")
  suspend fun getGist(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
  ): GistResponse

  /** Fetch a single gist with raw HTTP response headers for conditional ETag caching. */
  @GET("gists/{id}")
  suspend fun getGistWithResponse(
    @Path("id") id: String,
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Header("Authorization") authHeader: String? = null,
  ): Response<GistResponse>

  /** Fetch public gists across GitHub. */
  @GET("gists/public")
  suspend fun getPublicGists(
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
    @Query("since") since: String? = null,
  ): List<GistResponse>

  /** Fetch public gists with raw HTTP response headers for conditional ETag caching. */
  @GET("gists/public")
  suspend fun getPublicGistsWithResponse(
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  /** Fetch starred gists for the authenticated user. */
  @GET("gists/starred")
  suspend fun getStarredGists(
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
    @Query("since") since: String? = null,
  ): List<GistResponse>

  /** Fetch starred gists with raw HTTP response headers for conditional ETag caching. */
  @GET("gists/starred")
  suspend fun getStarredGistsWithResponse(
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  /** Fetch gists for a specific user by [username]. */
  @GET("users/{username}/gists")
  suspend fun getUserGists(
    @Path("username") username: String,
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): List<GistResponse>

  /** Fetch user gists with raw HTTP response headers for conditional ETag caching. */
  @GET("users/{username}/gists")
  suspend fun getUserGistsWithResponse(
    @Path("username") username: String,
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  /** Create a new gist on GitHub using the provided [request] payload and GITHUB_PAT token. */
  @POST("gists")
  suspend fun createGist(
    @Body request: GistRequest,
    @Header("Authorization") authHeader: String? = null,
  ): GistResponse

  /** Update an existing gist on GitHub identified by [id]. */
  @PATCH("gists/{id}")
  suspend fun updateGist(
    @Path("id") id: String,
    @Body request: GistRequest,
    @Header("Authorization") authHeader: String? = null,
  ): GistResponse

  /** Delete a gist on GitHub identified by [id]. */
  @DELETE("gists/{id}")
  suspend fun deleteGist(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
  ): Response<Unit>

  /** Fetch paginated revision commit history for a gist. */
  @GET("gists/{id}/commits")
  suspend fun getGistCommitsWithResponse(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<com.example.data.remote.model.GistHistoryResponse>>

  /** Fetch a specific revision of a gist. */
  @GET("gists/{id}/{sha}")
  suspend fun getGistRevision(
    @Path("id") id: String,
    @Path("sha") sha: String,
    @Header("Authorization") authHeader: String? = null,
  ): GistResponse

  /** Star a gist on GitHub. */
  @PUT("gists/{id}/star")
  suspend fun starGist(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
  ): Response<Unit>

  /** Unstar a gist on GitHub. */
  @DELETE("gists/{id}/star")
  suspend fun unstarGist(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
  ): Response<Unit>

  /** Check if a gist is starred on GitHub. */
  @GET("gists/{id}/star")
  suspend fun checkIsStarred(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
  ): Response<Unit>

  /** Retrieve the authenticated user's profile information. */
  @GET("user")
  suspend fun getAuthenticatedUser(
    @Header("Authorization") authHeader: String? = null,
  ): GistOwnerResponse

  /** Fork a gist to the authenticated user's account. */
  @POST("gists/{id}/forks")
  suspend fun forkGist(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
  ): GistResponse

  /** Retrieve comments for a gist. */
  @GET("gists/{id}/comments")
  suspend fun getGistComments(
    @Path("id") id: String,
    @Header("Authorization") authHeader: String? = null,
  ): List<GistCommentResponse>

  /** Retrieve comments for a gist with raw HTTP response headers for conditional ETag caching. */
  @GET("gists/{id}/comments")
  suspend fun getGistCommentsWithResponse(
    @Path("id") id: String,
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Header("Authorization") authHeader: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistCommentResponse>>

  /** Create a comment on a gist. */
  @POST("gists/{id}/comments")
  suspend fun createGistComment(
    @Path("id") id: String,
    @Body request: GistCommentRequest,
    @Header("Authorization") authHeader: String? = null,
  ): GistCommentResponse

  /** Update an existing comment on a gist. */
  @PATCH("gists/{id}/comments/{comment_id}")
  suspend fun updateGistComment(
    @Path("id") id: String,
    @Path("comment_id") commentId: Long,
    @Body request: GistCommentRequest,
    @Header("Authorization") authHeader: String? = null,
  ): GistCommentResponse

  /** Delete a comment on a gist. */
  @DELETE("gists/{id}/comments/{comment_id}")
  suspend fun deleteGistComment(
    @Path("id") id: String,
    @Path("comment_id") commentId: Long,
    @Header("Authorization") authHeader: String? = null,
  ): Response<Unit>
}

typealias GitHubGistApi = GithubGistApi
