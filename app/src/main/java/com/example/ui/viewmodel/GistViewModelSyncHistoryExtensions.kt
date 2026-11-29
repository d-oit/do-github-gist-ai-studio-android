package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** Extension methods for managing synchronization history events in [GistViewModel]. */
fun GistViewModel.clearSyncHistory() {
  viewModelScope.launch { repository.clearSyncHistory() }
}

fun GistViewModel.deleteSyncEvent(id: Long) {
  viewModelScope.launch { repository.deleteSyncEvent(id) }
}
