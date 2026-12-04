package com.example.data.repository

import com.example.data.remote.api.ConditionalApiResult
import com.example.data.remote.api.GitHubLinkHeaderParser
import com.example.data.remote.api.GitHubPagination
import com.example.data.remote.api.extractETag
import com.example.data.remote.api.toConditionalApiResult
import com.example.data.remote.model.GistResponse

private const val HTTP_NOT_MODIFIED = 304
private const val ETAG_KEY_STARRED_LIST = "gists_starred"
private const val ETAG_PREFIX_GIST_DETAIL = "gist:"
private const val ETAG_PREFIX_GIST_COMMENTS = "gist_comments:"
private const val ETAG_PREFIX_GISTS_PAGE = "gists_page:"
private const val ETAG_PREFIX_PUBLIC_GISTS_PAGE = "public_gists_page:"
private const val ETAG_PREFIX_USER_GISTS_PAGE = "user_gists_page:"

data class ConditionalFetchResult(
  val fetchedCount: Int,
  val wasNotModified: Boolean,
  val hasMorePages: Boolean,
  val page: Int = GitHubPagination.MIN_PAGE,
  val perPage: Int = GitHubPagination.DEFAULT_PER_PAGE,
  val nextPage: Int? = if (hasMorePages) page + 1 else null,
  val lastPage: Int? = null,
)

data class PagedRemoteGistsResult(
  val items: List<GistResponse>,
  val page: Int,
  val perPage: Int,
  val hasMorePages: Boolean,
  val nextPage: Int? = if (hasMorePages) page + 1 else null,
  val lastPage: Int? = null,
)

internal fun pageEtagKey(page: Int, perPage: Int): String =
  "$ETAG_PREFIX_GISTS_PAGE${page}_$perPage"

internal fun GistRepository.getGistDetailEtag(id: String): String? =
  configPrefs.getResourceEtag("$ETAG_PREFIX_GIST_DETAIL$id")

internal fun GistRepository.saveGistDetailEtag(id: String, etag: String?) {
  configPrefs.setResourceEtag("$ETAG_PREFIX_GIST_DETAIL$id", etag)
}

internal fun GistRepository.getStarredListEtag(
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = GitHubPagination.DEFAULT_PER_PAGE,
): String? {
  val safePage = GitHubPagination.sanitizePage(page)
  val key =
    if (safePage == GitHubPagination.MIN_PAGE) {
      ETAG_KEY_STARRED_LIST
    } else {
      "${ETAG_KEY_STARRED_LIST}_${safePage}_${GitHubPagination.sanitizePerPage(perPage)}"
    }
  return configPrefs.getResourceEtag(key)
}

internal fun GistRepository.saveStarredListEtag(
  etag: String?,
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = GitHubPagination.DEFAULT_PER_PAGE,
) {
  val safePage = GitHubPagination.sanitizePage(page)
  val key =
    if (safePage == GitHubPagination.MIN_PAGE) {
      ETAG_KEY_STARRED_LIST
    } else {
      "${ETAG_KEY_STARRED_LIST}_${safePage}_${GitHubPagination.sanitizePerPage(perPage)}"
    }
  configPrefs.setResourceEtag(key, etag)
}

internal fun GistRepository.getGistCommentsEtag(gistId: String): String? =
  configPrefs.getResourceEtag("$ETAG_PREFIX_GIST_COMMENTS$gistId")

internal fun GistRepository.saveGistCommentsEtag(gistId: String, etag: String?) {
  configPrefs.setResourceEtag("$ETAG_PREFIX_GIST_COMMENTS$gistId", etag)
}

internal fun GistRepository.invalidateGistCommentsEtag(gistId: String) {
  configPrefs.setResourceEtag("$ETAG_PREFIX_GIST_COMMENTS$gistId", null)
}

internal fun GistRepository.invalidateStarredEtag() {
  configPrefs.setResourceEtag(ETAG_KEY_STARRED_LIST, null)
}

internal fun GistRepository.invalidateListEtags(gistId: String? = null) {
  configPrefs.setGistsListEtag(null)
  configPrefs.setResourceEtag(ETAG_KEY_STARRED_LIST, null)
  if (!gistId.isNullOrBlank()) {
    saveGistDetailEtag(gistId, null)
    invalidateGistCommentsEtag(gistId)
  }
}

/**
 * Fetches Gists using GitHub API `page` and `per_page` parameters combined with conditional
 * `If-None-Match` ETag headers and RFC 8288 `Link` header pagination parsing to minimize bandwidth
 * and preserve GitHub REST API rate-limit quota.
 */
suspend fun GistRepository.fetchFromRemoteConditional(
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<ConditionalFetchResult> {
  if (configPrefs.getGithubToken().trim().isEmpty()) {
    return Result.failure(Exception("GitHub token is not configured"))
  }
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return try {
    val etagToSend =
      if (safePage == GitHubPagination.MIN_PAGE) {
        configPrefs.getGistsListEtag()
      } else {
        configPrefs.getResourceEtag(pageEtagKey(safePage, safePerPage))
      }
    val response =
      apiService.getGistsWithResponse(
        ifNoneMatch = etagToSend,
        page = safePage,
        perPage = safePerPage,
      )
    val linkHeader = response.headers()["Link"] ?: response.headers()["link"]
    val pageLinks = GitHubLinkHeaderParser.parse(linkHeader)

    if (response.code() == HTTP_NOT_MODIFIED) {
      val cachedHasMore =
        if (pageLinks.hasAnyLink) {
          pageLinks.hasNextPage
        } else {
          configPrefs.getPageHasMore(safePage, safePerPage) ?: true
        }
      return Result.success(
        ConditionalFetchResult(
          fetchedCount = 0,
          wasNotModified = true,
          hasMorePages = cachedHasMore,
          page = safePage,
          perPage = safePerPage,
          nextPage = pageLinks.nextPage ?: if (cachedHasMore) safePage + 1 else null,
          lastPage = pageLinks.lastPage,
        ),
      )
    }
    if (!response.isSuccessful) {
      return Result.failure(
        Exception("GitHub API error: HTTP ${response.code()} ${response.message()}"),
      )
    }
    val newEtag = response.headers()["ETag"] ?: response.headers()["etag"]
    if (!newEtag.isNullOrBlank()) {
      if (safePage == GitHubPagination.MIN_PAGE) {
        configPrefs.setGistsListEtag(newEtag)
      } else {
        configPrefs.setResourceEtag(pageEtagKey(safePage, safePerPage), newEtag)
      }
    }
    val items = response.body().orEmpty()
    fetchAndPersistRemoteResponses(items)
    val hasMore =
      GitHubLinkHeaderParser.resolveHasMorePages(
        linkHeader = linkHeader,
        fetchedCount = items.size,
        perPage = safePerPage,
      )
    configPrefs.setPageHasMore(safePage, safePerPage, hasMore)
    Result.success(
      ConditionalFetchResult(
        fetchedCount = items.size,
        wasNotModified = false,
        hasMorePages = hasMore,
        page = safePage,
        perPage = safePerPage,
        nextPage = pageLinks.nextPage ?: if (hasMore) safePage + 1 else null,
        lastPage = pageLinks.lastPage,
      ),
    )
  } catch (e: Exception) {
    Result.failure(e)
  }
}

/**
 * Fetches a page of authenticated user's Gists directly from GitHub API using explicit `page` and
 * `per_page` parameters, parsing `Link` headers when available.
 */
suspend fun GistRepository.fetchGistsDirectlyPaginated(
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<PagedRemoteGistsResult> {
  if (configPrefs.getGithubToken().trim().isEmpty()) {
    return Result.failure(Exception("GitHub token is not configured"))
  }
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return try {
    val response =
      apiService.getGistsWithResponse(ifNoneMatch = null, page = safePage, perPage = safePerPage)
    if (!response.isSuccessful) {
      return Result.failure(
        Exception("GitHub API error: HTTP ${response.code()} ${response.message()}"),
      )
    }
    val items = response.body().orEmpty()
    val linkHeader = response.headers()["Link"] ?: response.headers()["link"]
    val pageLinks = GitHubLinkHeaderParser.parse(linkHeader)
    val hasMore =
      GitHubLinkHeaderParser.resolveHasMorePages(
        linkHeader = linkHeader,
        fetchedCount = items.size,
        perPage = safePerPage,
      )
    Result.success(
      PagedRemoteGistsResult(
        items = items,
        page = safePage,
        perPage = safePerPage,
        hasMorePages = hasMore,
        nextPage = pageLinks.nextPage ?: if (hasMore) safePage + 1 else null,
        lastPage = pageLinks.lastPage,
      ),
    )
  } catch (e: Exception) {
    Result.failure(e)
  }
}

/** Fetches a paginated slice of the global public GitHub Gist feed (does not require a PAT). */
suspend fun GistRepository.fetchPublicGists(
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<List<GistResponse>> {
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return try {
    Result.success(apiService.getPublicGists(page = safePage, perPage = safePerPage))
  } catch (e: Exception) {
    Result.failure(e)
  }
}

/** Fetches a paginated slice of public Gists authored by a specific GitHub [username]. */
suspend fun GistRepository.fetchUserGists(
  username: String,
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<List<GistResponse>> {
  val trimmed = username.trim().removePrefix("@")
  if (trimmed.isEmpty()) {
    return Result.failure(IllegalArgumentException("Enter a GitHub username to browse"))
  }
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return try {
    Result.success(
      apiService.getUserGists(username = trimmed, page = safePage, perPage = safePerPage),
    )
  } catch (e: Exception) {
    Result.failure(e)
  }
}

/** Fetches a paginated Explorer page for public feed or a specific GitHub user. */
suspend fun GistRepository.fetchPublicGistsPaginated(
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<PagedRemoteGistsResult> {
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return fetchPublicGists(page = safePage, perPage = safePerPage).map { items ->
    val hasMore = items.size >= safePerPage
    PagedRemoteGistsResult(
      items = items,
      page = safePage,
      perPage = safePerPage,
      hasMorePages = hasMore,
      nextPage = if (hasMore) safePage + 1 else null,
    )
  }
}

suspend fun GistRepository.fetchUserGistsPaginated(
  username: String,
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<PagedRemoteGistsResult> {
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return fetchUserGists(username = username, page = safePage, perPage = safePerPage).map { items ->
    val hasMore = items.size >= safePerPage
    PagedRemoteGistsResult(
      items = items,
      page = safePage,
      perPage = safePerPage,
      hasMorePages = hasMore,
      nextPage = if (hasMore) safePage + 1 else null,
    )
  }
}

/**
 * Conditionally fetches a page of public Gists using `If-None-Match` ETag headers, returning
 * [ConditionalApiResult.NotModified] on `304` or [ConditionalApiResult.Modified] with persisted
 * ETag validators and RFC 8288 pagination links.
 */
suspend fun GistRepository.fetchPublicGistsConditional(
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<ConditionalApiResult<PagedRemoteGistsResult>> {
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  val etagKey = "$ETAG_PREFIX_PUBLIC_GISTS_PAGE${safePage}_$safePerPage"
  return try {
    val savedEtag = configPrefs.getResourceEtag(etagKey)
    val response =
      apiService.getPublicGistsWithResponse(
        ifNoneMatch = savedEtag,
        page = safePage,
        perPage = safePerPage,
      )
    when (val conditional = response.toConditionalApiResult()) {
      is ConditionalApiResult.NotModified -> {
        Result.success(
          ConditionalApiResult.NotModified(
            eTag = conditional.eTag ?: savedEtag,
            lastModified = conditional.lastModified,
            linkHeader = conditional.linkHeader,
          ),
        )
      }
      is ConditionalApiResult.Modified -> {
        val freshEtag = conditional.eTag ?: response.extractETag()
        if (!freshEtag.isNullOrBlank()) {
          configPrefs.setResourceEtag(etagKey, freshEtag)
        }
        val items = conditional.data
        val linkHeader = conditional.linkHeader
        val pageLinks = GitHubLinkHeaderParser.parse(linkHeader)
        val hasMore =
          GitHubLinkHeaderParser.resolveHasMorePages(
            linkHeader = linkHeader,
            fetchedCount = items.size,
            perPage = safePerPage,
          )
        Result.success(
          ConditionalApiResult.Modified(
            data =
              PagedRemoteGistsResult(
                items = items,
                page = safePage,
                perPage = safePerPage,
                hasMorePages = hasMore,
                nextPage = pageLinks.nextPage ?: if (hasMore) safePage + 1 else null,
                lastPage = pageLinks.lastPage,
              ),
            eTag = freshEtag,
            lastModified = conditional.lastModified,
            linkHeader = linkHeader,
          ),
        )
      }
    }
  } catch (e: Exception) {
    Result.failure(e)
  }
}

/**
 * Conditionally fetches a page of public Gists for [username] using `If-None-Match` ETag headers.
 */
suspend fun GistRepository.fetchUserGistsConditional(
  username: String,
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<ConditionalApiResult<PagedRemoteGistsResult>> {
  val trimmed = username.trim().removePrefix("@")
  if (trimmed.isEmpty()) {
    return Result.failure(IllegalArgumentException("Enter a GitHub username to browse"))
  }
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  val etagKey = "$ETAG_PREFIX_USER_GISTS_PAGE${trimmed}_${safePage}_$safePerPage"
  return try {
    val savedEtag = configPrefs.getResourceEtag(etagKey)
    val response =
      apiService.getUserGistsWithResponse(
        username = trimmed,
        ifNoneMatch = savedEtag,
        page = safePage,
        perPage = safePerPage,
      )
    when (val conditional = response.toConditionalApiResult()) {
      is ConditionalApiResult.NotModified -> {
        Result.success(
          ConditionalApiResult.NotModified(
            eTag = conditional.eTag ?: savedEtag,
            lastModified = conditional.lastModified,
            linkHeader = conditional.linkHeader,
          ),
        )
      }
      is ConditionalApiResult.Modified -> {
        val freshEtag = conditional.eTag ?: response.extractETag()
        if (!freshEtag.isNullOrBlank()) {
          configPrefs.setResourceEtag(etagKey, freshEtag)
        }
        val items = conditional.data
        val linkHeader = conditional.linkHeader
        val pageLinks = GitHubLinkHeaderParser.parse(linkHeader)
        val hasMore =
          GitHubLinkHeaderParser.resolveHasMorePages(
            linkHeader = linkHeader,
            fetchedCount = items.size,
            perPage = safePerPage,
          )
        Result.success(
          ConditionalApiResult.Modified(
            data =
              PagedRemoteGistsResult(
                items = items,
                page = safePage,
                perPage = safePerPage,
                hasMorePages = hasMore,
                nextPage = pageLinks.nextPage ?: if (hasMore) safePage + 1 else null,
                lastPage = pageLinks.lastPage,
              ),
            eTag = freshEtag,
            lastModified = conditional.lastModified,
            linkHeader = linkHeader,
          ),
        )
      }
    }
  } catch (e: Exception) {
    Result.failure(e)
  }
}
