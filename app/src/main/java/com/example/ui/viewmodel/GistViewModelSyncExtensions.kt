package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.example.core.error.SyncErrorHandler
import com.example.data.remote.api.GitHubPagination
import com.example.data.repository.SyncStatus
import com.example.data.repository.fetchFromRemoteConditional
import com.example.data.repository.syncWithGitHub
import kotlinx.coroutines.launch

@Suppress("UNUSED_PARAMETER")
fun GistViewModel.refreshGists(context: Context? = null) {
  if (_isOfflineOnly.value) {
    _statusMessage.value = "Offline-Only mode is enabled. Sync is paused."
    return
  }
  viewModelScope.launch {
    clearMessages()
    _loadMoreError.value = null
    _isRefreshing.value = true
    repository.updateSyncStatus(SyncStatus.Syncing)
    val perPage = _gistsPerPage.value
    val result =
      repository.fetchFromRemoteConditional(page = GitHubPagination.MIN_PAGE, perPage = perPage)
    result
      .onSuccess { fetchResult ->
        _currentRemotePage.value = fetchResult.page
        _hasMoreRemotePages.value = fetchResult.hasMorePages
        if (fetchResult.lastPage != null || !fetchResult.wasNotModified) {
          _totalKnownRemotePages.value = fetchResult.lastPage
        }
        val msg =
          if (fetchResult.wasNotModified) {
            "Gists are already up to date"
          } else {
            "Gists updated successfully"
          }
        repository.updateSyncStatus(SyncStatus.Success(msg, System.currentTimeMillis()))
        repository.recordSyncEvent(
          status = "SUCCESS",
          message = msg,
          cachedCount = repository.gistDao.getSyncedGists().size,
          trigger = "REFRESH",
        )
        _statusMessage.value = msg
      }
      .onFailure { error ->
        val classified = SyncErrorHandler.classifyError(error)
        repository.updateSyncStatus(SyncStatus.Error(classified, System.currentTimeMillis()))
        repository.recordSyncEvent(
          status = "ERROR",
          message = classified,
          failedCount = 1,
          trigger = "REFRESH",
        )
        _errorMessage.value = classified
      }
    _isRefreshing.value = false
  }
}

fun GistViewModel.loadMoreGists() {
  if (_isOfflineOnly.value || _isLoadingMoreGists.value || !_hasMoreRemotePages.value) return
  viewModelScope.launch {
    _isLoadingMoreGists.value = true
    _loadMoreError.value = null
    val nextPage = _currentRemotePage.value + 1
    val perPage = _gistsPerPage.value
    val result = repository.fetchFromRemoteConditional(page = nextPage, perPage = perPage)
    result
      .onSuccess { fetchResult ->
        _currentRemotePage.value = fetchResult.page
        _hasMoreRemotePages.value = fetchResult.hasMorePages
        if (fetchResult.lastPage != null) {
          _totalKnownRemotePages.value = fetchResult.lastPage
        }
        _statusMessage.value =
          when {
            fetchResult.wasNotModified -> "Page $nextPage is already up to date"
            fetchResult.fetchedCount > 0 ->
              "Loaded ${fetchResult.fetchedCount} more Gist(s) from page $nextPage"
            else -> "No more Gists on GitHub"
          }
      }
      .onFailure { error ->
        val classified = SyncErrorHandler.classifyError(error)
        _loadMoreError.value = classified
        _errorMessage.value = classified
      }
    _isLoadingMoreGists.value = false
  }
}

fun GistViewModel.syncAll() {
  if (_isOfflineOnly.value) {
    _statusMessage.value = "Offline-Only mode is enabled. Sync is paused."
    return
  }
  viewModelScope.launch {
    _isSyncing.value = true
    clearMessages()
    repository.updateSyncStatus(SyncStatus.Syncing)
    val result = repository.syncWithGitHub(trigger = "MANUAL")
    result
      .onSuccess { msg ->
        repository.updateSyncStatus(SyncStatus.Success(msg, System.currentTimeMillis()))
        _statusMessage.value = msg
      }
      .onFailure { error ->
        val classified = SyncErrorHandler.classifyError(error)
        repository.updateSyncStatus(SyncStatus.Error(classified, System.currentTimeMillis()))
        _errorMessage.value = classified
      }
    _isSyncing.value = false
  }
}

fun GistViewModel.dismissSyncError() {
  repository.clearSyncStatus()
}
