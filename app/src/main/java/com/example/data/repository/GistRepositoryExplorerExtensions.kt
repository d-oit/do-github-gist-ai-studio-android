package com.example.data.repository

import com.example.data.remote.model.GistResponse

private const val HTTP_NOT_MODIFIED = 304
private const val DEFAULT_EXPLORER_PER_PAGE = 30
private const val ETAG_KEY_STARRED_LIST = "gists_starred"
private const val ETAG_PREFIX_GIST_DETAIL = "gist:"
private const val ETAG_PREFIX_GISTS_PAGE = "gists_page:"

data class ConditionalFetchResult(
  val fetchedCount: Int,
  val wasNotModified: Boolean,
  val hasMorePages: Boolean
)

internal fun pageEtagKey(page: Int, perPage: Int): String =
  "$ETAG_PREFIX_GISTS_PAGE${page}_$perPage"

internal fun GistRepository.getGistDetailEtag(id: String): String? =
  configPrefs.getResourceEtag("$ETAG_PREFIX_GIST_DETAIL$id")

internal fun GistRepository.saveGistDetailEtag(id: String, etag: String?) {
  configPrefs.setResourceEtag("$ETAG_PREFIX_GIST_DETAIL$id", etag)
}

internal fun GistRepository.getStarredListEtag(): String? =
  configPrefs.getResourceEtag(ETAG_KEY_STARRED_LIST)

internal fun GistRepository.saveStarredListEtag(etag: String?) {
  configPrefs.setResourceEtag(ETAG_KEY_STARRED_LIST, etag)
}

internal fun GistRepository.invalidateStarredEtag() {
  configPrefs.setResourceEtag(ETAG_KEY_STARRED_LIST, null)
}

internal fun GistRepository.invalidateListEtags(gistId: String? = null) {
  configPrefs.setGistsListEtag(null)
  configPrefs.setResourceEtag(ETAG_KEY_STARRED_LIST, null)
  if (!gistId.isNullOrBlank()) {
    saveGistDetailEtag(gistId, null)
  }
}

/**
 * Fetches Gists using conditional `If-None-Match` ETag headers across paginated responses to avoid
 * redundant downloads and preserve GitHub REST API rate-limit quota on `304 Not Modified`.
 */
suspend fun GistRepository.fetchFromRemoteConditional(
  page: Int = 1,
  perPage: Int = DEFAULT_EXPLORER_PER_PAGE
): Result<ConditionalFetchResult> {
  if (configPrefs.getGithubToken().trim().isEmpty()) {
    return Result.failure(Exception("GitHub token is not configured"))
  }
  return try {
    val etagToSend =
      if (page == 1) {
        configPrefs.getGistsListEtag()
      } else {
        configPrefs.getResourceEtag(pageEtagKey(page, perPage))
      }
    val response =
      apiService.getGistsWithResponse(ifNoneMatch = etagToSend, page = page, perPage = perPage)
    if (response.code() == HTTP_NOT_MODIFIED) {
      return Result.success(
        ConditionalFetchResult(fetchedCount = 0, wasNotModified = true, hasMorePages = true)
      )
    }
    if (!response.isSuccessful) {
      return Result.failure(
        Exception("GitHub API error: HTTP ${response.code()} ${response.message()}")
      )
    }
    val newEtag = response.headers()["ETag"] ?: response.headers()["etag"]
    if (!newEtag.isNullOrBlank()) {
      if (page == 1) {
        configPrefs.setGistsListEtag(newEtag)
      } else {
        configPrefs.setResourceEtag(pageEtagKey(page, perPage), newEtag)
      }
    }
    val items = response.body().orEmpty()
    fetchAndPersistRemoteResponses(items)
    Result.success(
      ConditionalFetchResult(
        fetchedCount = items.size,
        wasNotModified = false,
        hasMorePages = items.size >= perPage
      )
    )
  } catch (e: Exception) {
    Result.failure(e)
  }
}

/** Fetches the global public GitHub Gist feed (does not require a PAT). */
suspend fun GistRepository.fetchPublicGists(
  page: Int = 1,
  perPage: Int = DEFAULT_EXPLORER_PER_PAGE
): Result<List<GistResponse>> {
  return try {
    Result.success(apiService.getPublicGists(page = page, perPage = perPage))
  } catch (e: Exception) {
    Result.failure(e)
  }
}

/** Fetches public Gists authored by a specific GitHub [username]. */
suspend fun GistRepository.fetchUserGists(
  username: String,
  page: Int = 1,
  perPage: Int = DEFAULT_EXPLORER_PER_PAGE
): Result<List<GistResponse>> {
  val trimmed = username.trim().removePrefix("@")
  if (trimmed.isEmpty()) {
    return Result.failure(IllegalArgumentException("Enter a GitHub username to browse"))
  }
  return try {
    Result.success(apiService.getUserGists(username = trimmed, page = page, perPage = perPage))
  } catch (e: Exception) {
    Result.failure(e)
  }
}
