package com.example.data.remote.api

import com.example.data.remote.model.GistCommentRequest
import com.example.data.remote.model.GistCommentResponse
import com.example.data.remote.model.GistHistoryResponse
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistRequest
import com.example.data.remote.model.GistResponse
import com.example.data.remote.model.UpdateGistRequest
import retrofit2.HttpException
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

/** Standard HTTP conditional caching and GitHub pagination header constants. */
object GitHubHttpHeaders {
  const val HEADER_IF_NONE_MATCH = "If-None-Match"
  const val HEADER_IF_MODIFIED_SINCE = "If-Modified-Since"
  const val HEADER_ETAG = "ETag"
  const val HEADER_LAST_MODIFIED = "Last-Modified"
  const val HEADER_LINK = "Link"
  const val HEADER_CACHE_CONTROL = "Cache-Control"
  const val HTTP_NOT_MODIFIED = 304
}

/**
 * Result of executing a conditional HTTP request against the GitHub Gist API with `If-None-Match`
 * or `If-Modified-Since` headers.
 */
sealed interface ConditionalApiResult<out T> {
  val eTag: String?
  val lastModified: String?
  val linkHeader: String?

  /** The remote resource changed (or had no prior validator) and returned a fresh [data] body. */
  data class Modified<T>(
    val data: T,
    override val eTag: String? = null,
    override val lastModified: String? = null,
    override val linkHeader: String? = null,
  ) : ConditionalApiResult<T>

  /**
   * The server returned HTTP `304 Not Modified` matching the client's cached ETag/Last-Modified
   * validator; the local Room cache remains authoritative with zero body transfer.
   */
  data class NotModified<T>(
    override val eTag: String? = null,
    override val lastModified: String? = null,
    override val linkHeader: String? = null,
  ) : ConditionalApiResult<T>
}

fun Response<*>.extractETag(): String? =
  headers()[GitHubHttpHeaders.HEADER_ETAG] ?: headers()["etag"]

fun Response<*>.extractLastModified(): String? =
  headers()[GitHubHttpHeaders.HEADER_LAST_MODIFIED] ?: headers()["last-modified"]

fun Response<*>.extractLinkHeader(): String? =
  headers()[GitHubHttpHeaders.HEADER_LINK] ?: headers()["link"]

/**
 * Converts a Retrofit [Response] from an ETag-enabled endpoint into a [ConditionalApiResult],
 * distinguishing `304 Not Modified` short-circuits from fresh `2xx` payloads and throwing
 * [HttpException] on error status codes.
 */
fun <T> Response<T>.toConditionalApiResult(): ConditionalApiResult<T> {
  val eTag = extractETag()
  val lastModified = extractLastModified()
  val linkHeader = extractLinkHeader()

  if (code() == GitHubHttpHeaders.HTTP_NOT_MODIFIED) {
    return ConditionalApiResult.NotModified(
      eTag = eTag,
      lastModified = lastModified,
      linkHeader = linkHeader,
    )
  }

  if (!isSuccessful) {
    throw HttpException(this)
  }

  val body = checkNotNull(body()) { "Expected non-null response body for HTTP ${code()}" }
  return ConditionalApiResult.Modified(
    data = body,
    eTag = eTag,
    lastModified = lastModified,
    linkHeader = linkHeader,
  )
}

/**
 * Dedicated Retrofit service interface for the GitHub Gist REST API v3 with explicit ETag
 * (`If-None-Match`) and `If-Modified-Since` conditional caching headers across all read endpoints.
 *
 * Returning [Response] preserves HTTP status codes (`304 Not Modified` vs `200 OK`) and response
 * validators (`ETag`, `Last-Modified`, `Link`) so the repository can implement offline-first
 * caching without redundant Room writes or GitHub API rate-limit consumption.
 */
interface GitHubGistConditionalApiService {

  /**
   * Conditionally fetch gists for the authenticated user (or public gists if unauthenticated).
   * Returns `304 Not Modified` when [ifNoneMatch] matches the current server `ETag`.
   */
  @GET("gists")
  suspend fun fetchGists(
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
    @Header(GitHubHttpHeaders.HEADER_IF_MODIFIED_SINCE) ifModifiedSince: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
    @Query("since") since: String? = null,
  ): Response<List<GistResponse>>

  /** Conditionally fetch paginated public gists with `If-None-Match` ETag revalidation. */
  @GET("gists/public")
  suspend fun fetchPublicGists(
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
    @Header(GitHubHttpHeaders.HEADER_IF_MODIFIED_SINCE) ifModifiedSince: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
    @Query("since") since: String? = null,
  ): Response<List<GistResponse>>

  /** Conditionally fetch starred gists for the authenticated user. */
  @GET("gists/starred")
  suspend fun fetchStarredGists(
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
    @Header(GitHubHttpHeaders.HEADER_IF_MODIFIED_SINCE) ifModifiedSince: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
    @Query("since") since: String? = null,
  ): Response<List<GistResponse>>

  /** Conditionally fetch public gists authored by a specific GitHub [username]. */
  @GET("users/{username}/gists")
  suspend fun fetchUserGists(
    @Path("username") username: String,
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
    @Header(GitHubHttpHeaders.HEADER_IF_MODIFIED_SINCE) ifModifiedSince: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
    @Query("since") since: String? = null,
  ): Response<List<GistResponse>>

  /** Conditionally fetch full details for a single gist by [id]. */
  @GET("gists/{id}")
  suspend fun fetchGist(
    @Path("id") id: String,
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
    @Header(GitHubHttpHeaders.HEADER_IF_MODIFIED_SINCE) ifModifiedSince: String? = null,
  ): Response<GistResponse>

  /** Conditionally fetch paginated commit revisions for a gist by [id]. */
  @GET("gists/{id}/commits")
  suspend fun fetchGistCommits(
    @Path("id") id: String,
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistHistoryResponse>>

  /** Conditionally fetch a specific immutable revision snapshot for a gist by [sha]. */
  @GET("gists/{id}/{sha}")
  suspend fun fetchGistRevision(
    @Path("id") id: String,
    @Path("sha") sha: String,
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
  ): Response<GistResponse>

  /** Conditionally fetch comments for a gist by [id]. */
  @GET("gists/{id}/comments")
  suspend fun fetchGistComments(
    @Path("id") id: String,
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
    @Query("page") page: Int? = null,
    @Query("per_page") perPage: Int? = null,
  ): Response<List<GistCommentResponse>>

  /** Conditionally fetch the authenticated GitHub user profile. */
  @GET("user")
  suspend fun fetchAuthenticatedUser(
    @Header(GitHubHttpHeaders.HEADER_IF_NONE_MATCH) ifNoneMatch: String? = null,
  ): Response<GistOwnerResponse>

  @POST("gists") suspend fun createGist(@Body request: GistRequest): GistResponse

  @PATCH("gists/{id}")
  suspend fun updateGist(@Path("id") id: String, @Body request: GistRequest): GistResponse

  @PATCH("gists/{id}")
  suspend fun patchGist(
    @Path("id") id: String,
    @Body request: UpdateGistRequest,
  ): GistResponse

  @DELETE("gists/{id}") suspend fun deleteGist(@Path("id") id: String): Response<Unit>

  @GET("gists/{id}/star") suspend fun checkIsStarred(@Path("id") id: String): Response<Unit>

  @PUT("gists/{id}/star") suspend fun starGist(@Path("id") id: String): Response<Unit>

  @DELETE("gists/{id}/star") suspend fun unstarGist(@Path("id") id: String): Response<Unit>

  @POST("gists/{id}/forks") suspend fun forkGist(@Path("id") id: String): GistResponse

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
