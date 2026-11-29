package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.repository.batchAddTag
import com.example.data.repository.batchDeleteGists
import com.example.data.repository.batchTogglePin
import com.example.data.repository.batchToggleStar
import kotlinx.coroutines.launch

fun GistViewModel.batchDeleteGists(ids: List<String>) {
  if (ids.isEmpty()) return
  viewModelScope.launch {
    clearMessages()
    val res = repository.batchDeleteGists(ids)
    res
      .onSuccess { count ->
        _statusMessage.value = "Deleted $count ${if (count == 1) "gist" else "gists"}"
      }
      .onFailure { err -> _errorMessage.value = "Batch delete failed: ${err.message}" }
  }
}

fun GistViewModel.batchTogglePin(ids: List<String>, pin: Boolean) {
  if (ids.isEmpty()) return
  viewModelScope.launch {
    clearMessages()
    repository.batchTogglePin(ids, pin)
    _statusMessage.value =
      "${if (pin) "Pinned" else "Unpinned"} ${ids.size} ${if (ids.size == 1) "gist" else "gists"}"
  }
}

fun GistViewModel.batchToggleStar(ids: List<String>, star: Boolean) {
  if (ids.isEmpty()) return
  viewModelScope.launch {
    clearMessages()
    repository.batchToggleStar(ids, star)
    _statusMessage.value =
      "${if (star) "Starred" else "Unstarred"} ${ids.size} ${if (ids.size == 1) "gist" else "gists"}"
  }
}

fun GistViewModel.batchAddTag(ids: List<String>, tag: String) {
  if (ids.isEmpty() || tag.isBlank()) return
  viewModelScope.launch {
    clearMessages()
    repository.batchAddTag(ids, tag)
    _statusMessage.value =
      "Added tag '$tag' to ${ids.size} ${if (ids.size == 1) "gist" else "gists"}"
  }
}
