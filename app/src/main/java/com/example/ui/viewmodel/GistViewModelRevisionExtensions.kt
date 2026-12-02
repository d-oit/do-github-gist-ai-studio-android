package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.remote.api.GitHubPagination
import com.example.data.repository.fetchGistCommitsPage
import com.example.data.repository.fetchGistRevisionCached
import kotlinx.coroutines.launch

/** Sentinel used to distinguish "use immediate parent" from "explicitly compare with empty". */
const val BASE_REVISION_INITIAL_EMPTY = "__initial_empty__"

fun GistViewModel.loadGistHistory(
  gistId: String,
  perPage: Int = GitHubPagination.DEFAULT_PER_PAGE,
) {
  _historyError.value = null
  _isLoadingHistory.value = true
  _isLoadingMoreHistory.value = false
  _historyList.value = null
  _historyCurrentPage.value = GitHubPagination.MIN_PAGE
  _hasMoreHistoryPages.value = false

  viewModelScope.launch {
    repository
      .fetchGistCommitsPage(gistId = gistId, page = GitHubPagination.MIN_PAGE, perPage = perPage)
      .onSuccess { result ->
        _historyList.value = result.commits
        _historyCurrentPage.value = result.page
        _hasMoreHistoryPages.value = result.hasMore
      }
      .onFailure { err ->
        _historyError.value = "Failed to load revisions: ${err.message ?: "Unknown error"}"
      }
    _isLoadingHistory.value = false
  }
}

fun GistViewModel.loadMoreGistHistory(
  gistId: String,
  perPage: Int = GitHubPagination.DEFAULT_PER_PAGE,
) {
  if (_isLoadingHistory.value || _isLoadingMoreHistory.value || !_hasMoreHistoryPages.value) return
  val nextPage = _historyCurrentPage.value + 1
  _isLoadingMoreHistory.value = true

  viewModelScope.launch {
    repository
      .fetchGistCommitsPage(gistId = gistId, page = nextPage, perPage = perPage)
      .onSuccess { result ->
        val existing = _historyList.value.orEmpty()
        val seenVersions = existing.mapNotNull { it.version }.toHashSet()
        val appended =
          result.commits.filter { commit ->
            val sha = commit.version
            sha == null || seenVersions.add(sha)
          }
        _historyList.value = existing + appended
        _historyCurrentPage.value = result.page
        _hasMoreHistoryPages.value = result.hasMore && appended.isNotEmpty()
      }
      .onFailure { err ->
        _errorMessage.value = "Failed to load more revisions: ${err.message ?: "Unknown error"}"
      }
    _isLoadingMoreHistory.value = false
  }
}

/**
 * Selects a revision commit [sha] to inspect. When [baseSha] is `null`, automatically compares
 * against the commit's immediate parent in [historyList] (or empty baseline for the initial
 * commit). Pass an explicit [baseSha] (or [BASE_REVISION_INITIAL_EMPTY]) to compare against any
 * arbitrary commit in the Gist's history.
 */
fun GistViewModel.selectRevision(gistId: String, sha: String?, baseSha: String? = null) {
  _selectedRevisionSha.value = sha
  if (sha == null) {
    _compareBaseRevisionSha.value = null
    _currentRevisionGist.value = null
    _parentRevisionGist.value = null
    _revisionContentError.value = null
    _isLoadingRevisionContent.value = false
    return
  }

  val history = _historyList.value.orEmpty()
  val currentIdx = history.indexOfFirst { it.version == sha }
  val resolvedBaseSha: String? =
    when (baseSha) {
      BASE_REVISION_INITIAL_EMPTY -> null
      null ->
        if (currentIdx != -1 && currentIdx + 1 < history.size) {
          history[currentIdx + 1].version
        } else {
          null
        }
      else -> baseSha
    }

  _compareBaseRevisionSha.value = resolvedBaseSha
  _isLoadingRevisionContent.value = true
  _revisionContentError.value = null
  _currentRevisionGist.value = null
  _parentRevisionGist.value = null

  viewModelScope.launch {
    repository
      .fetchGistRevisionCached(gistId, sha)
      .onSuccess { curGist ->
        _currentRevisionGist.value = curGist
        if (resolvedBaseSha != null) {
          repository
            .fetchGistRevisionCached(gistId, resolvedBaseSha)
            .onSuccess { baseGist -> _parentRevisionGist.value = baseGist }
            .onFailure { err ->
              _parentRevisionGist.value = null
              _revisionContentError.value =
                "Failed to load base revision ${resolvedBaseSha.take(7)}: ${err.message}"
            }
        } else {
          _parentRevisionGist.value = null
        }
      }
      .onFailure { err ->
        _revisionContentError.value =
          "Failed to load revision files: ${err.message ?: "Unknown error"}"
      }
    _isLoadingRevisionContent.value = false
  }
}

/** Switches the comparison base commit while keeping the currently inspected target commit. */
fun GistViewModel.selectBaseRevision(gistId: String, baseSha: String?) {
  val targetSha = _selectedRevisionSha.value ?: return
  val explicitBase = baseSha ?: BASE_REVISION_INITIAL_EMPTY
  selectRevision(gistId = gistId, sha = targetSha, baseSha = explicitBase)
}

/**
 * Navigates to the adjacent commit in [historyList]. Because GitHub returns commits newest-first,
 * [older] = `true` steps to `currentIdx + 1`, and [older] = `false` steps to `currentIdx - 1`.
 */
fun GistViewModel.stepToAdjacentRevision(gistId: String, older: Boolean) {
  val currentSha = _selectedRevisionSha.value ?: return
  val history = _historyList.value.orEmpty()
  val currentIdx = history.indexOfFirst { it.version == currentSha }
  if (currentIdx == -1) return
  val nextIdx = if (older) currentIdx + 1 else currentIdx - 1
  val nextSha = history.getOrNull(nextIdx)?.version ?: return
  selectRevision(gistId = gistId, sha = nextSha)
}

fun GistViewModel.clearPreviewRevisionState() {
  _historyList.value = null
  _isLoadingHistory.value = false
  _isLoadingMoreHistory.value = false
  _historyCurrentPage.value = GitHubPagination.MIN_PAGE
  _hasMoreHistoryPages.value = false
  _historyError.value = null
  _selectedRevisionSha.value = null
  _compareBaseRevisionSha.value = null
  _currentRevisionGist.value = null
  _parentRevisionGist.value = null
  _isLoadingRevisionContent.value = false
  _revisionContentError.value = null
}
