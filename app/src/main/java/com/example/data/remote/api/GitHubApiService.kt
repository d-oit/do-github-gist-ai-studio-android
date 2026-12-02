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
 * Retrofit interface mapping to the GitHub Gist API v3 endpoints. Standard request headers (Accept,
 * X-GitHub-Api-Version, Authorization) are automatically injected by
 * [com.example.data.remote.interceptor.GitHubAuthInterceptor].
 */
interface GitHubApiService {

  @GET("gists")
  suspend fun getGists(
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): List<GistResponse>

  @GET("gists")
  suspend fun getGistsWithResponse(
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  @GET("gists/public")
  suspend fun getPublicGists(
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): List<GistResponse>

  @GET("gists/public")
  suspend fun getPublicGistsWithResponse(
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  @GET("users/{username}/gists")
  suspend fun getUserGists(
    @Path("username") username: String,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): List<GistResponse>

  @GET("users/{username}/gists")
  suspend fun getUserGistsWithResponse(
    @Path("username") username: String,
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  @GET("gists/{id}") suspend fun getGist(@Path("id") id: String): GistResponse

  @GET("gists/{id}")
  suspend fun getGistWithResponse(
    @Path("id") id: String,
    @Header("If-None-Match") ifNoneMatch: String? = null,
  ): Response<GistResponse>

  @GET("user") suspend fun getAuthenticatedUser(): GistOwnerResponse

  @POST("gists") suspend fun createGist(@Body request: GistRequest): GistResponse

  @PATCH("gists/{id}")
  suspend fun updateGist(@Path("id") id: String, @Body request: GistRequest): GistResponse

  @GET("gists/{id}/commits")
  suspend fun getGistCommitsWithResponse(
    @Path("id") id: String,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<com.example.data.remote.model.GistHistoryResponse>>

  @GET("gists/{id}/{sha}")
  suspend fun getGistRevision(@Path("id") id: String, @Path("sha") sha: String): GistResponse

  @DELETE("gists/{id}") suspend fun deleteGist(@Path("id") id: String): Response<Unit>

  @GET("gists/{id}/star") suspend fun checkIsStarred(@Path("id") id: String): Response<Unit>

  @PUT("gists/{id}/star") suspend fun starGist(@Path("id") id: String): Response<Unit>

  @DELETE("gists/{id}/star") suspend fun unstarGist(@Path("id") id: String): Response<Unit>

  @GET("gists/starred")
  suspend fun getStarredGists(
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): List<GistResponse> = emptyList()

  @GET("gists/starred")
  suspend fun getStarredGistsWithResponse(
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistResponse>>

  @POST("gists/{id}/forks") suspend fun forkGist(@Path("id") id: String): GistResponse

  @GET("gists/{id}/comments")
  suspend fun getGistComments(@Path("id") id: String): List<GistCommentResponse>

  @GET("gists/{id}/comments")
  suspend fun getGistCommentsWithResponse(
    @Path("id") id: String,
    @Header("If-None-Match") ifNoneMatch: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistCommentResponse>>

  @POST("gists/{id}/comments")
  suspend fun createGistComment(
    @Path("id") id: String,
    @Body request: GistCommentRequest,
  ): GistCommentResponse

  @PATCH("gists/{id}/comments/{comment_id}")
  suspend fun updateGistComment(
    @Path("id") id: String,
    @Path("comment_id") commentId: Long,
    @Body request: GistCommentRequest,
  ): GistCommentResponse

  @DELETE("gists/{id}/comments/{comment_id}")
  suspend fun deleteGistComment(
    @Path("id") id: String,
    @Path("comment_id") commentId: Long,
  ): Response<Unit>
}
