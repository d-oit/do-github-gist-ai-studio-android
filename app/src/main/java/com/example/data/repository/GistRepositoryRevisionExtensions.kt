package com.example.data.repository

import com.example.data.remote.api.GitHubLinkHeaderParser
import com.example.data.remote.api.GitHubPagination
import com.example.data.remote.model.GistHistoryResponse
import com.example.data.remote.model.GistResponse
import java.io.IOException
import java.util.Collections
import retrofit2.HttpException

/** Result of fetching a page of GitHub Gist revision commits via `GET /gists/{id}/commits`. */
data class PagedGistHistoryResult(
  val commits: List<GistHistoryResponse>,
  val page: Int,
  val hasMore: Boolean,
)

/**
 * Bounded LRU in-memory cache for immutable `(gistId, sha)` revision snapshots returned by GitHub
 * (`GET /gists/{id}/{sha}`). Because git commit SHAs are content-addressed and immutable, caching
 * snapshots avoids redundant network calls when stepping across commits or comparing arbitrary
 * pairs of revisions.
 */
object GistRevisionSnapshotCache {
  private const val MAX_ENTRIES = 64

  private val cache: MutableMap<String, GistResponse> =
    Collections.synchronizedMap(
      object : LinkedHashMap<String, GistResponse>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(
          eldest: MutableMap.MutableEntry<String, GistResponse>?,
        ): Boolean {
          return size > MAX_ENTRIES
        }
      },
    )

  private fun cacheKey(gistId: String, sha: String): String = "$gistId@$sha"

  fun get(gistId: String, sha: String): GistResponse? = cache[cacheKey(gistId, sha)]

  fun put(gistId: String, sha: String, snapshot: GistResponse) {
    cache[cacheKey(gistId, sha)] = snapshot
  }

  fun clear() {
    cache.clear()
  }
}

private const val REVISION_TOKEN_MISSING_MSG = "GitHub token is not configured"
private const val HTTP_NOT_FOUND_CODE = 404

/**
 * Fetches a page of revision commits for [gistId] using GitHub's `GET /gists/{id}/commits` endpoint
 * and parses RFC 8288 `Link` headers to determine whether more pages exist.
 *
 * On page 1, if `/commits` returns an empty list or HTTP 404 on a minimal/legacy endpoint, falls
 * back gracefully to the embedded `history` array from `GET /gists/{id}`.
 */
suspend fun GistRepository.fetchGistCommitsPage(
  gistId: String,
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = GitHubPagination.DEFAULT_PER_PAGE,
): Result<PagedGistHistoryResult> {
  if (configPrefs.getGithubToken().trim().isEmpty()) {
    return Result.failure(IllegalStateException(REVISION_TOKEN_MISSING_MSG))
  }
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return try {
    val response =
      apiService.getGistCommitsWithResponse(id = gistId, page = safePage, perPage = safePerPage)
    if (response.isSuccessful) {
      val commits = response.body().orEmpty()
      if (commits.isEmpty() && safePage == GitHubPagination.MIN_PAGE) {
        val fallbackHistory = fetchFallbackHistoryFromGistDetail(gistId)
        Result.success(
          PagedGistHistoryResult(commits = fallbackHistory, page = safePage, hasMore = false),
        )
      } else {
        val linkHeader = response.headers()["Link"] ?: response.headers()["link"]
        val hasMore =
          GitHubLinkHeaderParser.resolveHasMorePages(
            linkHeader = linkHeader,
            fetchedCount = commits.size,
            perPage = safePerPage,
          )
        Result.success(
          PagedGistHistoryResult(commits = commits, page = safePage, hasMore = hasMore),
        )
      }
    } else if (response.code() == HTTP_NOT_FOUND_CODE && safePage == GitHubPagination.MIN_PAGE) {
      val fallbackHistory = fetchFallbackHistoryFromGistDetail(gistId)
      if (fallbackHistory.isNotEmpty()) {
        Result.success(
          PagedGistHistoryResult(commits = fallbackHistory, page = safePage, hasMore = false),
        )
      } else {
        Result.failure(HttpException(response))
      }
    } else {
      Result.failure(HttpException(response))
    }
  } catch (e: IOException) {
    Result.failure(e)
  } catch (e: HttpException) {
    Result.failure(e)
  } catch (e: IllegalStateException) {
    Result.failure(e)
  } catch (e: RuntimeException) {
    Result.failure(e)
  }
}

private suspend fun GistRepository.fetchFallbackHistoryFromGistDetail(
  gistId: String,
): List<GistHistoryResponse> {
  return try {
    apiService.getGist(gistId).history.orEmpty()
  } catch (_: IOException) {
    emptyList()
  } catch (_: HttpException) {
    emptyList()
  } catch (_: RuntimeException) {
    emptyList()
  }
}

/**
 * Fetches an immutable revision snapshot for `(gistId, sha)`, consulting
 * [GistRevisionSnapshotCache] first to avoid duplicate network round-trips across commit switches.
 */
suspend fun GistRepository.fetchGistRevisionCached(
  gistId: String,
  sha: String,
): Result<GistResponse> {
  GistRevisionSnapshotCache.get(gistId, sha)?.let { cached ->
    return Result.success(cached)
  }
  return fetchRemoteGistRevision(gistId, sha).onSuccess { snapshot ->
    GistRevisionSnapshotCache.put(gistId, sha, snapshot)
  }
}
