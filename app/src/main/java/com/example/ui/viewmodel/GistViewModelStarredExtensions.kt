package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.core.error.SyncErrorHandler
import com.example.data.repository.fetchStarredGists
import kotlinx.coroutines.launch

/**
 * Extension functions for [GistViewModel] to handle starred Gist synchronization and workflows
 * without exceeding class LOC boundaries.
 */
fun GistViewModel.fetchStarredGists(onComplete: ((Boolean) -> Unit)? = null) {
  if (isOfflineOnly.value) {
    _statusMessage.value = "Offline-Only mode is enabled. Starred sync is paused."
    onComplete?.invoke(false)
    return
  }
  viewModelScope.launch {
    clearMessages()
    _statusMessage.value = "Fetching starred gists from GitHub..."
    val result = repository.fetchStarredGists()
    result
      .onSuccess {
        _statusMessage.value = "Starred Gists synchronized successfully"
        onComplete?.invoke(true)
      }
      .onFailure { error ->
        val classified = SyncErrorHandler.classifyError(error)
        _errorMessage.value = classified
        onComplete?.invoke(false)
      }
  }
}
