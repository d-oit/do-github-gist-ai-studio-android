package com.example.data.remote.interceptor

import java.util.Locale
import okhttp3.Interceptor
import okhttp3.Response

/**
 * OkHttp network interceptor that ensures `GET` responses carrying `ETag` or `Last-Modified`
 * validators remain eligible for private conditional revalidation in OkHttp's disk `Cache`.
 *
 * Responses explicitly marked `Cache-Control: no-store` are never modified.
 */
class ETagCacheControlNetworkInterceptor : Interceptor {

  override fun intercept(chain: Interceptor.Chain): Response {
    val request = chain.request()
    val response = chain.proceed(request)

    if (!request.method.equals(METHOD_GET, ignoreCase = true) || !response.isSuccessful) {
      return response
    }

    val hasValidator =
      !response.header(HEADER_ETAG).isNullOrBlank() ||
        !response.header(HEADER_LAST_MODIFIED).isNullOrBlank()
    if (!hasValidator) {
      return response
    }

    val rawCacheControl = response.header(HEADER_CACHE_CONTROL)
    if (
      rawCacheControl != null && rawCacheControl.lowercase(Locale.US).contains(DIRECTIVE_NO_STORE)
    ) {
      return response
    }

    val builder = response.newBuilder().removeHeader(HEADER_PRAGMA)
    if (rawCacheControl.isNullOrBlank()) {
      builder.header(HEADER_CACHE_CONTROL, DEFAULT_REVALIDATE_CACHE_CONTROL)
    }
    return builder.build()
  }

  companion object {
    private const val METHOD_GET = "GET"
    private const val HEADER_ETAG = "ETag"
    private const val HEADER_LAST_MODIFIED = "Last-Modified"
    private const val HEADER_CACHE_CONTROL = "Cache-Control"
    private const val HEADER_PRAGMA = "Pragma"
    private const val DIRECTIVE_NO_STORE = "no-store"
    private const val DEFAULT_REVALIDATE_CACHE_CONTROL = "private, max-age=0, must-revalidate"
  }
}
