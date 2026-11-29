package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.repository.ConflictGistData
import com.example.data.repository.ConflictResolutionStrategy
import com.example.data.repository.resolveConflict
import kotlinx.coroutines.launch

fun GistViewModel.resolveConflict(strategy: ConflictResolutionStrategy) {
  val conflict = activeConflict.value ?: return
  viewModelScope.launch {
    _isResolvingConflict.value = true
    val result = repository.resolveConflict(conflict, strategy)
    _isResolvingConflict.value = false
    if (result.isFailure) {
      val errorMsg = result.exceptionOrNull()?.message ?: "Failed to resolve conflict"
      _errorMessage.value = errorMsg
    } else {
      val successMsg =
        when (strategy) {
          ConflictResolutionStrategy.KEEP_LOCAL -> "Local edits kept and synced to GitHub."
          ConflictResolutionStrategy.ACCEPT_REMOTE -> "Remote changes accepted from GitHub."
          ConflictResolutionStrategy.SAVE_AS_COPY ->
            "Local edits saved as a new draft; remote changes accepted."
        }
      _statusMessage.value = successMsg
    }
  }
}

fun GistViewModel.dismissConflict() {
  repository.setActiveConflict(null)
}

fun GistViewModel.triggerConflict(conflict: ConflictGistData) {
  repository.setActiveConflict(conflict)
}
