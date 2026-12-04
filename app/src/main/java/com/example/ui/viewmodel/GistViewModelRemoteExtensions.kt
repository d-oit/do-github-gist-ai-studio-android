package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.remote.api.GitHubPagination
import com.example.data.repository.fetchGistsDirectlyPaginated
import com.example.data.repository.fetchPublicGistsPaginated
import com.example.data.repository.fetchUserGistsPaginated
import kotlinx.coroutines.launch

fun GistViewModel.forkGist(id: String) {
  if (isOfflineOnly.value) {
    _errorMessage.value = "Cannot fork while in Offline-Only mode."
    return
  }
  viewModelScope.launch {
    _isForking.value = id
    repository
      .forkGist(id)
      .onSuccess {
        repository.updateSyncStatus(
          com.example.data.repository.SyncStatus.Success(
            "Successfully forked and saved locally!",
            System.currentTimeMillis(),
          ),
        )
        fetchRemoteGistsDirectly()
      }
      .onFailure { error ->
        val classified = com.example.core.error.SyncErrorHandler.classifyError(error)
        repository.updateSyncStatus(
          com.example.data.repository.SyncStatus.Error(classified, System.currentTimeMillis()),
        )
      }
    _isForking.value = null
  }
}

fun GistViewModel.setExplorerMode(mode: ExplorerMode) {
  _explorerMode.value = mode
  _remoteError.value = null
  _explorerPage.value = GitHubPagination.MIN_PAGE
  _explorerHasMorePages.value = false
  if (mode != ExplorerMode.USER || _explorerUsername.value.isNotBlank()) {
    fetchRemoteGistsDirectly()
  }
}

fun GistViewModel.updateExplorerUsername(username: String) {
  _explorerUsername.value = username
}

fun GistViewModel.fetchRemoteGistsDirectly() {
  if (isOfflineOnly.value) {
    _remoteError.value = "Offline-Only mode is enabled."
    return
  }
  viewModelScope.launch {
    _isFetchingRemote.value = true
    _remoteError.value = null
    val perPage = _gistsPerPage.value
    val result =
      when (_explorerMode.value) {
        ExplorerMode.MINE ->
          repository.fetchGistsDirectlyPaginated(
            page = GitHubPagination.MIN_PAGE,
            perPage = perPage,
          )
        ExplorerMode.PUBLIC ->
          repository.fetchPublicGistsPaginated(page = GitHubPagination.MIN_PAGE, perPage = perPage)
        ExplorerMode.USER ->
          repository.fetchUserGistsPaginated(
            username = _explorerUsername.value,
            page = GitHubPagination.MIN_PAGE,
            perPage = perPage,
          )
      }
    result
      .onSuccess { paged ->
        _remoteGists.value = paged.items
        _explorerPage.value = paged.page
        _explorerHasMorePages.value = paged.hasMorePages
      }
      .onFailure { error ->
        _remoteError.value = error.localizedMessage ?: error.message ?: "Unknown error"
      }
    _isFetchingRemote.value = false
  }
}

fun GistViewModel.loadMoreRemoteGists() {
  if (
    isOfflineOnly.value ||
      _isFetchingRemote.value ||
      _isLoadingMoreRemote.value ||
      !_explorerHasMorePages.value
  ) {
    return
  }
  viewModelScope.launch {
    _isLoadingMoreRemote.value = true
    _remoteError.value = null
    val nextPage = _explorerPage.value + 1
    val perPage = _gistsPerPage.value
    val result =
      when (_explorerMode.value) {
        ExplorerMode.MINE ->
          repository.fetchGistsDirectlyPaginated(page = nextPage, perPage = perPage)
        ExplorerMode.PUBLIC ->
          repository.fetchPublicGistsPaginated(page = nextPage, perPage = perPage)
        ExplorerMode.USER ->
          repository.fetchUserGistsPaginated(
            username = _explorerUsername.value,
            page = nextPage,
            perPage = perPage,
          )
      }
    result
      .onSuccess { paged ->
        val merged = (_remoteGists.value + paged.items).distinctBy { it.id ?: it.hashCode() }
        _remoteGists.value = merged
        _explorerPage.value = paged.page
        _explorerHasMorePages.value = paged.hasMorePages
      }
      .onFailure { error ->
        _remoteError.value = error.localizedMessage ?: error.message ?: "Unknown error"
      }
    _isLoadingMoreRemote.value = false
  }
}
