package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.core.error.SyncErrorHandler
import com.example.data.repository.fetchStarredGists
import com.example.data.repository.toggleStarWithStatus
import kotlinx.coroutines.launch

/**
 * Extension functions for [GistViewModel] to handle starred Gist synchronization and offline-first
 * star/unstar toggle workflows without exceeding class LOC boundaries.
 */
internal fun GistViewModel.executeToggleStar(id: String) {
  if (_starringGistIds.value.contains(id)) return
  viewModelScope.launch {
    _starringGistIds.value = _starringGistIds.value + id
    clearMessages()
    try {
      val result = repository.toggleStarWithStatus(id)
      result
        .onSuccess { outcome ->
          _statusMessage.value =
            when {
              outcome.syncedToServer && outcome.isStarred -> "Starred on GitHub"
              outcome.syncedToServer && !outcome.isStarred -> "Removed star on GitHub"
              outcome.pendingSync && outcome.isStarred -> "Starred offline — queued for sync"
              outcome.pendingSync && !outcome.isStarred -> "Unstarred offline — queued for sync"
              outcome.isStarred -> "Starred local draft"
              else -> "Removed star from draft"
            }
        }
        .onFailure { error ->
          val classified = SyncErrorHandler.classifyError(error)
          _errorMessage.value = "Star operation failed: $classified"
        }
    } finally {
      _starringGistIds.value = _starringGistIds.value - id
    }
  }
}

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
