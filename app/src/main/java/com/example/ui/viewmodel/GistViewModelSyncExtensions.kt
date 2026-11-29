package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.example.core.error.SyncErrorHandler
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
    _isRefreshing.value = true
    repository.updateSyncStatus(SyncStatus.Syncing)
    val result = repository.fetchFromRemoteConditional(page = 1)
    result
      .onSuccess { fetchResult ->
        _currentRemotePage.value = 1
        _hasMoreRemotePages.value = fetchResult.hasMorePages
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
          trigger = "REFRESH"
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
          trigger = "REFRESH"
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
    val nextPage = _currentRemotePage.value + 1
    val result = repository.fetchFromRemoteConditional(page = nextPage)
    result
      .onSuccess { fetchResult ->
        _currentRemotePage.value = nextPage
        _hasMoreRemotePages.value = fetchResult.hasMorePages
        _statusMessage.value =
          if (fetchResult.fetchedCount > 0) {
            "Loaded ${fetchResult.fetchedCount} more Gist(s) from page $nextPage"
          } else {
            "No more Gists on GitHub"
          }
      }
      .onFailure { error -> _errorMessage.value = SyncErrorHandler.classifyError(error) }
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
