package com.example.data.remote.cache

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl

/** Snapshot of conditional HTTP ETag cache telemetry for diagnostics and verification. */
data class ConditionalCacheStats(
  val conditionalRequestsSent: Int = 0,
  val notModifiedHits: Int = 0,
  val freshNetworkResponses: Int = 0,
  val invalidations: Int = 0,
)

/**
 * Thread-safe, persistent store for HTTP `ETag` and `Last-Modified` validators scoped by canonical
 * URL and a privacy-safe SHA-256 fingerprint of the `Authorization` header.
 *
 * Preferences are loaded lazily on first background access to avoid StrictMode disk-read violations
 * during application startup.
 */
class EtagCacheStore(private val context: Context) {

  private val etagMemoryCache = ConcurrentHashMap<String, String>()
  private val lastModifiedMemoryCache = ConcurrentHashMap<String, String>()
  private val prefsRef = AtomicReference<SharedPreferences?>(null)

  private val conditionalRequestsCount = AtomicInteger(0)
  private val notModifiedHitsCount = AtomicInteger(0)
  private val freshResponsesCount = AtomicInteger(0)
  private val invalidationsCount = AtomicInteger(0)

  private val _stats = MutableStateFlow(ConditionalCacheStats())
  val stats: StateFlow<ConditionalCacheStats> = _stats.asStateFlow()

  private fun prefs(): SharedPreferences {
    val existing = prefsRef.get()
    if (existing != null) return existing
    val created = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return if (prefsRef.compareAndSet(null, created)) {
      hydrateMemoryFromPrefs(created)
      created
    } else {
      prefsRef.get() ?: created
    }
  }

  private fun hydrateMemoryFromPrefs(sharedPreferences: SharedPreferences) {
    sharedPreferences.all.forEach { (key, value) ->
      val strValue = value as? String ?: return@forEach
      if (strValue.isBlank()) return@forEach
      when {
        key.startsWith(PREFIX_ETAG) -> etagMemoryCache[key.removePrefix(PREFIX_ETAG)] = strValue
        key.startsWith(PREFIX_LAST_MODIFIED) ->
          lastModifiedMemoryCache[key.removePrefix(PREFIX_LAST_MODIFIED)] = strValue
      }
    }
  }

  fun getEtag(cacheKey: String): String? {
    prefs()
    return etagMemoryCache[cacheKey]?.takeIf { it.isNotBlank() }
  }

  fun putEtag(cacheKey: String, etag: String) {
    val trimmed = etag.trim()
    if (trimmed.isEmpty()) return
    etagMemoryCache[cacheKey] = trimmed
    prefs().edit().putString("$PREFIX_ETAG$cacheKey", trimmed).apply()
  }

  fun getLastModified(cacheKey: String): String? {
    prefs()
    return lastModifiedMemoryCache[cacheKey]?.takeIf { it.isNotBlank() }
  }

  fun putLastModified(cacheKey: String, lastModified: String) {
    val trimmed = lastModified.trim()
    if (trimmed.isEmpty()) return
    lastModifiedMemoryCache[cacheKey] = trimmed
    prefs().edit().putString("$PREFIX_LAST_MODIFIED$cacheKey", trimmed).apply()
  }

  /**
   * Invalidates cached validators affected by a mutating request (e.g., `POST /gists`, `PATCH
   * /gists/{id}`, `DELETE /gists/{id}`, `PUT /gists/{id}/star`).
   */
  fun invalidateForMutation(url: HttpUrl, authHeader: String?) {
    val authScope = authFingerprint(authHeader)
    val path = url.encodedPath
    val sharedPreferences = prefs()
    val editor = sharedPreferences.edit()
    var removedAny = false

    val keysToInvalidate =
      (etagMemoryCache.keys + lastModifiedMemoryCache.keys)
        .filter { key -> shouldInvalidateKey(key, authScope, path) }
        .toSet()

    keysToInvalidate.forEach { key ->
      etagMemoryCache.remove(key)
      lastModifiedMemoryCache.remove(key)
      editor.remove("$PREFIX_ETAG$key")
      editor.remove("$PREFIX_LAST_MODIFIED$key")
      removedAny = true
    }

    if (removedAny) {
      editor.apply()
      invalidationsCount.incrementAndGet()
      publishStats()
    }
  }

  fun clearAll() {
    etagMemoryCache.clear()
    lastModifiedMemoryCache.clear()
    prefs().edit().clear().apply()
    invalidationsCount.incrementAndGet()
    publishStats()
  }

  fun recordConditionalRequestSent() {
    conditionalRequestsCount.incrementAndGet()
    publishStats()
  }

  fun recordNotModifiedHit() {
    notModifiedHitsCount.incrementAndGet()
    publishStats()
  }

  fun recordFreshNetworkResponse() {
    freshResponsesCount.incrementAndGet()
    publishStats()
  }

  fun resetStats() {
    conditionalRequestsCount.set(0)
    notModifiedHitsCount.set(0)
    freshResponsesCount.set(0)
    invalidationsCount.set(0)
    publishStats()
  }

  private fun publishStats() {
    _stats.value =
      ConditionalCacheStats(
        conditionalRequestsSent = conditionalRequestsCount.get(),
        notModifiedHits = notModifiedHitsCount.get(),
        freshNetworkResponses = freshResponsesCount.get(),
        invalidations = invalidationsCount.get(),
      )
  }

  private fun shouldInvalidateKey(key: String, authScope: String, mutatedPath: String): Boolean {
    if (!key.startsWith("$authScope|")) return false
    val keyUrlPart = key.substringAfter("|")
    val keyPath = keyUrlPart.substringBefore("?")

    if (keyPath == mutatedPath) return true

    val isGistMutation = mutatedPath.startsWith(PATH_GISTS)
    if (!isGistMutation) return false

    // Any gist creation, update, deletion, fork, or star change affects list endpoints
    if (keyPath == PATH_GISTS || keyPath == PATH_STARRED_GISTS || keyPath == PATH_PUBLIC_GISTS) {
      return true
    }

    // Sub-resource mutations (e.g., /gists/{id}/star or /gists/{id}/comments/{cid})
    // invalidate both the sub-resource collection and the parent /gists/{id}
    val segments = mutatedPath.trim('/').split('/')
    if (segments.size >= MIN_GIST_ID_SEGMENTS && segments[0] == SEGMENT_GISTS) {
      val gistBasePath = "/$SEGMENT_GISTS/${segments[1]}"
      if (keyPath == gistBasePath || keyPath.startsWith("$gistBasePath/")) {
        return true
      }
    }
    return false
  }

  companion object {
    private const val PREFS_NAME = "gist_http_etag_cache"
    private const val PREFIX_ETAG = "etag:"
    private const val PREFIX_LAST_MODIFIED = "lm:"
    private const val PATH_GISTS = "/gists"
    private const val PATH_STARRED_GISTS = "/gists/starred"
    private const val PATH_PUBLIC_GISTS = "/gists/public"
    private const val SEGMENT_GISTS = "gists"
    private const val MIN_GIST_ID_SEGMENTS = 2
    private const val AUTH_FINGERPRINT_HEX_LENGTH = 16
    private const val ANONYMOUS_SCOPE = "anon"

    fun cacheKeyFor(url: HttpUrl, authHeader: String?): String {
      val scope = authFingerprint(authHeader)
      val normalizedQuery =
        if (url.querySize > 0) {
          val sortedPairs =
            (0 until url.querySize)
              .map { idx -> url.queryParameterName(idx) to (url.queryParameterValue(idx) ?: "") }
              .sortedWith(compareBy({ it.first }, { it.second }))
              .joinToString("&") { (name, value) -> "$name=$value" }
          "?$sortedPairs"
        } else {
          ""
        }
      return "$scope|${url.encodedPath}$normalizedQuery"
    }

    fun authFingerprint(authHeader: String?): String {
      val trimmed = authHeader?.trim().orEmpty()
      if (trimmed.isEmpty()) return ANONYMOUS_SCOPE
      val digestBytes: ByteArray =
        MessageDigest.getInstance("SHA-256").digest(trimmed.toByteArray(Charsets.UTF_8))
      return digestBytes
        .joinToString(separator = "") { byte -> String.format(Locale.US, "%02x", byte) }
        .take(AUTH_FINGERPRINT_HEX_LENGTH)
    }
  }
}
