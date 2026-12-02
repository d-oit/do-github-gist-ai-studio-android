package com.example.data.remote.interceptor

import com.example.data.remote.cache.EtagCacheStore
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.CacheControl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * OkHttp application interceptor integrating RFC 9111 conditional ETag caching into the Retrofit
 * client pipeline.
 *
 * Behavior:
 * - For `GET` requests carrying an explicit `If-None-Match` header (such as repository conditional
 *   sync endpoints returning `retrofit2.Response`), preserves the caller's conditional header so
 *   raw `304 Not Modified` responses reach the repository for zero-write short-circuiting.
 * - For all other `GET` requests without explicit cache directives, attaches `Cache-Control:
 *   max-age=0` so OkHttp's disk `Cache` automatically revalidates cached entries using
 *   `If-None-Match` and transparently serves the cached body on `304 Not Modified` without causing
 *   Retrofit deserialization errors.
 * - Tracks `ETag` and `Last-Modified` validators in [EtagCacheStore] and records conditional
 *   revalidation metrics.
 * - Automatically invalidates affected cached validators whenever a mutating request (`POST`,
 *   `PATCH`, `PUT`, `DELETE`) succeeds.
 */
class ETagConditionalCacheInterceptor(private val etagCacheStore: EtagCacheStore) : Interceptor {

  override fun intercept(chain: Interceptor.Chain): Response {
    val originalRequest = chain.request()
    val method = originalRequest.method.uppercase(Locale.US)
    val authHeader = originalRequest.header(HEADER_AUTHORIZATION)

    if (method != METHOD_GET) {
      val response = chain.proceed(originalRequest)
      if (response.isSuccessful && method in MUTATING_METHODS) {
        etagCacheStore.invalidateForMutation(originalRequest.url, authHeader)
      }
      return response
    }

    val cacheKey = EtagCacheStore.cacheKeyFor(originalRequest.url, authHeader)
    val explicitIfNoneMatch = originalRequest.header(HEADER_IF_NONE_MATCH)

    val requestToProceed =
      if (!explicitIfNoneMatch.isNullOrBlank()) {
        etagCacheStore.recordConditionalRequestSent()
        originalRequest
      } else if (originalRequest.header(HEADER_CACHE_CONTROL).isNullOrBlank()) {
        // OkHttp skips the disk cache entirely when request Cache-Control has `no-cache`, whereas
        // `max-age=0` forces conditional revalidation via `If-None-Match` and transparently serves
        // the cached response body on HTTP 304 Not Modified.
        originalRequest
          .newBuilder()
          .cacheControl(CacheControl.Builder().maxAge(0, TimeUnit.SECONDS).build())
          .build()
      } else {
        originalRequest
      }

    val response = chain.proceed(requestToProceed)

    val networkCode = response.networkResponse?.code
    val wasOkHttpRevalidated304 = networkCode == HTTP_NOT_MODIFIED
    val wasDirect304 = response.code == HTTP_NOT_MODIFIED

    when {
      wasDirect304 -> {
        etagCacheStore.recordNotModifiedHit()
        storeValidators(cacheKey, response)
      }
      wasOkHttpRevalidated304 -> {
        etagCacheStore.recordConditionalRequestSent()
        etagCacheStore.recordNotModifiedHit()
        storeValidators(cacheKey, response)
        return response.newBuilder().header(HEADER_CACHE_REVALIDATED, CODE_NOT_MODIFIED_STR).build()
      }
      response.isSuccessful -> {
        etagCacheStore.recordFreshNetworkResponse()
        storeValidators(cacheKey, response)
      }
    }

    return response
  }

  private fun storeValidators(cacheKey: String, response: Response) {
    val etag = response.header(HEADER_ETAG)
    if (!etag.isNullOrBlank()) {
      etagCacheStore.putEtag(cacheKey, etag)
    }
    val lastModified = response.header(HEADER_LAST_MODIFIED)
    if (!lastModified.isNullOrBlank()) {
      etagCacheStore.putLastModified(cacheKey, lastModified)
    }
  }

  companion object {
    const val HEADER_CACHE_REVALIDATED = "X-ETag-Revalidated"
    private const val HEADER_AUTHORIZATION = "Authorization"
    private const val HEADER_IF_NONE_MATCH = "If-None-Match"
    private const val HEADER_CACHE_CONTROL = "Cache-Control"
    private const val HEADER_ETAG = "ETag"
    private const val HEADER_LAST_MODIFIED = "Last-Modified"
    private const val METHOD_GET = "GET"
    private const val HTTP_NOT_MODIFIED = 304
    private const val CODE_NOT_MODIFIED_STR = "304"
    private val MUTATING_METHODS = setOf("POST", "PATCH", "PUT", "DELETE")
  }
}
