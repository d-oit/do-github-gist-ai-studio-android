package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.local.pref.AutoSavedDraft
import com.example.data.local.pref.DraftFile
import com.example.data.repository.importGistById
import kotlinx.coroutines.launch

fun GistViewModel.saveSearchQuery(query: String) {
  if (query.isBlank()) return
  viewModelScope.launch { repository.saveSearchQuery(query) }
}

fun GistViewModel.deleteSearchQuery(query: String) {
  viewModelScope.launch { repository.deleteSearchQuery(query) }
}

fun GistViewModel.clearSearchHistory() {
  viewModelScope.launch { repository.clearSearchHistory() }
}

fun GistViewModel.getAutoSavedDraft(editingGistId: String?): AutoSavedDraft? {
  return configPrefs.getAutoSavedDraft(editingGistId)
}

fun GistViewModel.saveAutoSavedDraft(
  editingGistId: String?,
  description: String,
  files: List<Pair<String, String>>,
  isPublic: Boolean,
  isPinned: Boolean,
  tags: List<String>,
) {
  val draftFiles = files.map { DraftFile(it.first, it.second) }
  val draft =
    AutoSavedDraft(
      editingGistId = editingGistId,
      description = description,
      files = draftFiles,
      isPublic = isPublic,
      isPinned = isPinned,
      tags = tags,
      timestamp = System.currentTimeMillis(),
    )
  configPrefs.saveAutoSavedDraft(draft)
}

fun GistViewModel.clearAutoSavedDraft(editingGistId: String?) {
  configPrefs.clearAutoSavedDraft(editingGistId)
}

fun GistViewModel.detectLanguage(filename: String, content: String? = null): String {
  return repository.detectLanguage(filename, content)
}

fun GistViewModel.detectLanguageResult(
  filename: String,
  content: String? = null,
): com.example.data.repository.LanguageDetectionResult {
  return repository.detectLanguageResult(filename, content)
}

fun GistViewModel.exportBackup(
  context: Context,
  uri: Uri,
  ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
  onResult: (Boolean, String) -> Unit,
) {
  BackupExporter.exportBackup(
    scope = viewModelScope,
    localGists = gists.value,
    context = context,
    uri = uri,
    ioDispatcher = ioDispatcher,
    onResult = onResult,
  )
}

fun GistViewModel.importBackup(
  context: Context,
  uri: Uri,
  ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
  onResult: (Boolean, String, Int) -> Unit,
) {
  BackupImporter.importBackup(
    scope = viewModelScope,
    repository = repository,
    context = context,
    uri = uri,
    ioDispatcher = ioDispatcher,
    onResult = onResult,
  )
}

fun GistViewModel.importGistById(queryOrId: String, onResult: (Boolean, String?) -> Unit) {
  if (isOfflineOnly.value) {
    onResult(false, "Cannot import while in Offline-Only mode.")
    return
  }
  viewModelScope.launch {
    _isDirectImporting.value = true
    val result = repository.importGistById(queryOrId)
    _isDirectImporting.value = false
    result
      .onSuccess {
        _statusMessage.value = "Imported gist successfully!"
        onResult(true, null)
      }
      .onFailure { err ->
        val msg = err.localizedMessage ?: err.message ?: "Failed to import Gist"
        _errorMessage.value = msg
        onResult(false, msg)
      }
  }
}
