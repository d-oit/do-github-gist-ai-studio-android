package com.example.data.repository

import com.example.data.local.entity.GistWithFiles
import com.example.data.remote.api.GitHubLinkHeaderParser
import com.example.data.remote.api.GitHubPagination
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val HTTP_NO_CONTENT = 204
private const val HTTP_NOT_MODIFIED = 304
private const val HTTP_SERVER_ERROR_MIN = 500
private const val HTTP_SERVER_ERROR_MAX = 599

/**
 * Outcome of an offline-first star/unstar toggle operation indicating both the resulting local star
 * state and whether the change was immediately persisted to GitHub or queued for offline sync.
 */
data class StarToggleResult(
  val gistId: String,
  val isStarred: Boolean,
  val syncedToServer: Boolean,
  val pendingSync: Boolean,
)

/**
 * Toggles the starred state of a Gist using an offline-first state machine:
 * 1. Immediately persists the toggled [isStarred] flag (and [isStarredDirty] for synced gists) to
 *    Room via an atomic `UPDATE` so child `gist_files` are never cascade-deleted.
 * 2. If the gist is local-only, Offline-Only mode is active, or no GitHub token is configured,
 *    returns immediately without making any network calls (keeping `isStarredDirty = true` for
 *    remote gists so `GistSyncWorker` pushes it when connectivity/sync resumes).
 * 3. When online, invokes `PUT /gists/{id}/star` or `DELETE /gists/{id}/star`:
 *     - On 2xx / 204 No Content: clears `isStarredDirty = false` and invalidates starred ETag
 *       cache.
 *     - On network failure or 5xx server error: retains optimistic local state with `isStarredDirty
 *       = true` for deferred sync.
 *     - On permanent 4xx client/auth rejection (e.g. 401/403/404): rolls back the local Room star
 *       state to match the server and returns [Result.failure].
 */
suspend fun GistRepository.toggleStarWithStatus(id: String): Result<StarToggleResult> {
  val previous = gistDao.getGistById(id) ?: return Result.failure(Exception("Gist not found"))
  val newStarred = !previous.gist.isStarred
  val isLocalOnly = previous.gist.isLocalOnly
  val pendingDirty = !isLocalOnly

  // 1. Optimistically update only star columns in Room (preserves all cached gist_files)
  gistDao.updateStarState(id = id, isStarred = newStarred, isStarredDirty = pendingDirty)

  if (isLocalOnly) {
    return Result.success(
      StarToggleResult(
        gistId = id,
        isStarred = newStarred,
        syncedToServer = false,
        pendingSync = false,
      ),
    )
  }

  val token = configPrefs.getGithubToken().trim()
  if (configPrefs.isOfflineOnly() || token.isEmpty()) {
    return Result.success(
      StarToggleResult(
        gistId = id,
        isStarred = newStarred,
        syncedToServer = false,
        pendingSync = true,
      ),
    )
  }

  // 2. Push star/unstar mutation to GitHub REST API
  return try {
    val response =
      if (newStarred) {
        apiService.starGist(id)
      } else {
        apiService.unstarGist(id)
      }
    when {
      response.isSuccessful || response.code() == HTTP_NO_CONTENT -> {
        gistDao.updateStarState(id = id, isStarred = newStarred, isStarredDirty = false)
        invalidateStarredEtag()
        Result.success(
          StarToggleResult(
            gistId = id,
            isStarred = newStarred,
            syncedToServer = true,
            pendingSync = false,
          ),
        )
      }
      response.code() in HTTP_SERVER_ERROR_MIN..HTTP_SERVER_ERROR_MAX -> {
        // Transient server outage: retain offline queue flag for retry
        Result.success(
          StarToggleResult(
            gistId = id,
            isStarred = newStarred,
            syncedToServer = false,
            pendingSync = true,
          ),
        )
      }
      else -> {
        // Permanent 4xx rejection (401/403/404/422): roll back optimistic local state
        gistDao.updateStarState(
          id = id,
          isStarred = previous.gist.isStarred,
          isStarredDirty = previous.gist.isStarredDirty,
        )
        Result.failure(
          Exception(
            "Failed to update star on GitHub: HTTP ${response.code()} ${response.message()}",
          ),
        )
      }
    }
  } catch (e: Exception) {
    // Offline / connectivity error: keep optimistic local state + isStarredDirty = true
    Result.success(
      StarToggleResult(
        gistId = id,
        isStarred = newStarred,
        syncedToServer = false,
        pendingSync = true,
      ),
    )
  }
}

/**
 * Extension functions for [GistRepository] supporting paginated, conditional ETag-cached
 * synchronization and querying of user-starred GitHub Gists.
 */
suspend fun GistRepository.fetchStarredGists(
  page: Int = GitHubPagination.MIN_PAGE,
  perPage: Int = configPrefs.getGistsPerPage(),
): Result<Unit> {
  val token = configPrefs.getGithubToken().trim()
  if (token.isEmpty()) {
    return Result.failure(Exception("GitHub token is not configured"))
  }
  val safePage = GitHubPagination.sanitizePage(page)
  val safePerPage = GitHubPagination.sanitizePerPage(perPage)
  return try {
    val savedEtag = getStarredListEtag(page = safePage, perPage = safePerPage)
    val listResponse =
      apiService.getStarredGistsWithResponse(
        ifNoneMatch = savedEtag,
        page = safePage,
        perPage = safePerPage,
      )
    if (listResponse.code() == HTTP_NOT_MODIFIED) {
      return Result.success(Unit)
    }
    if (!listResponse.isSuccessful) {
      return Result.failure(
        Exception("GitHub API error: HTTP ${listResponse.code()} ${listResponse.message()}"),
      )
    }
    val newListEtag = listResponse.headers()["ETag"] ?: listResponse.headers()["etag"]
    if (!newListEtag.isNullOrBlank()) {
      saveStarredListEtag(etag = newListEtag, page = safePage, perPage = safePerPage)
    }

    val responses = listResponse.body().orEmpty()
    val linkHeader = listResponse.headers()["Link"] ?: listResponse.headers()["link"]
    val hasMorePages =
      GitHubLinkHeaderParser.resolveHasMorePages(
        linkHeader = linkHeader,
        fetchedCount = responses.size,
        perPage = safePerPage,
      )
    val localUnsynced = gistDao.getUnsynchronizedGists()
    val unsyncedIds = localUnsynced.map { it.gist.id }.toSet()

    for (response in responses) {
      val id = response.id ?: continue
      if (unsyncedIds.contains(id)) continue

      val previousLocal = gistDao.getGistById(id)
      val savedDetailEtag =
        if (previousLocal != null && previousLocal.files.isNotEmpty()) {
          getGistDetailEtag(id)
        } else {
          null
        }
      val detailResponse =
        try {
          apiService.getGistWithResponse(id = id, ifNoneMatch = savedDetailEtag)
        } catch (e: Exception) {
          null
        }

      val isPinned = previousLocal?.gist?.isPinned ?: false
      val isStarredDirty = previousLocal?.gist?.isStarredDirty ?: false
      val isStarred = if (isStarredDirty) previousLocal?.gist?.isStarred ?: true else true

      if (
        detailResponse != null &&
          detailResponse.code() == HTTP_NOT_MODIFIED &&
          previousLocal != null
      ) {
        if (previousLocal.gist.isStarred != isStarred) {
          gistDao.updateStarState(
            id = id,
            isStarred = isStarred,
            isStarredDirty = previousLocal.gist.isStarredDirty,
          )
        }
        continue
      }

      val fullGist =
        if (detailResponse != null && detailResponse.isSuccessful) {
          val detailEtag = detailResponse.headers()["ETag"] ?: detailResponse.headers()["etag"]
          if (!detailEtag.isNullOrBlank()) {
            saveGistDetailEtag(id, detailEtag)
          }
          detailResponse.body() ?: response
        } else {
          response
        }

      saveResponseToDb(
        response = fullGist,
        isPinned = isPinned,
        isLocalOnly = false,
        isDirty = false,
        isStarred = isStarred,
        isStarredDirty = isStarredDirty,
      )
    }

    // Reconcile remotely unstarred gists when page 1 represents the full starred set
    if (safePage == GitHubPagination.MIN_PAGE && !hasMorePages) {
      val remoteStarredIds = responses.mapNotNull { it.id }.toSet()
      val cachedStarred = gistDao.getStarredGists()
      for (cached in cachedStarred) {
        val gist = cached.gist
        if (!gist.isLocalOnly && !gist.isStarredDirty && !remoteStarredIds.contains(gist.id)) {
          gistDao.updateStarState(id = gist.id, isStarred = false, isStarredDirty = false)
        }
      }
    }

    Result.success(Unit)
  } catch (e: Exception) {
    Result.failure(e)
  }
}

fun GistRepository.observeStarredGists(): Flow<List<GistWithFiles>> =
  gistDao.observeStarredGists().map { decryptGistWithFilesList(it) }

suspend fun GistRepository.getStarredGistsDirect(): List<GistWithFiles> =
  decryptGistWithFilesList(gistDao.getStarredGists())
