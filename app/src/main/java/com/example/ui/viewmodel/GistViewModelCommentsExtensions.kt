package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.CommentSyncBadgeState
import com.example.data.local.entity.toCommentResponse
import com.example.data.local.entity.toSyncBadgeState
import com.example.data.repository.deleteGistComment
import com.example.data.repository.fetchGistComments
import com.example.data.repository.observeGistComments
import com.example.data.repository.postGistComment
import com.example.data.repository.updateGistComment
import kotlinx.coroutines.launch

private suspend fun GistViewModel.syncCommentsSnapshotFromRoom(gistId: String) {
  val dao = repository.gistCommentDao ?: return
  val entities = dao.getCommentsForGist(gistId)
  _commentsList.value = entities.map { it.toCommentResponse() }
  _commentSyncStates.value = entities.associate { it.id to it.toSyncBadgeState() }
}

private fun GistViewModel.ensureObservingComments(gistId: String) {
  if (repository.gistCommentDao == null) return
  if (_observedCommentsGistId == gistId && _commentsObservationJob?.isActive == true) return
  _commentsObservationJob?.cancel()
  _observedCommentsGistId = gistId
  _commentsObservationJob = viewModelScope.launch {
    repository.observeGistComments(gistId).collect { entities ->
      _commentsList.value = entities.map { it.toCommentResponse() }
      _commentSyncStates.value = entities.associate { it.id to it.toSyncBadgeState() }
    }
  }
}

fun GistViewModel.loadComments(gistId: String) {
  ensureObservingComments(gistId)
  viewModelScope.launch {
    _isLoadingComments.value = true
    _commentsError.value = null
    val result = repository.fetchGistComments(gistId)
    result
      .onSuccess { comments ->
        if (repository.gistCommentDao == null) {
          _commentsList.value = comments
          _commentSyncStates.value = emptyMap()
        } else {
          syncCommentsSnapshotFromRoom(gistId)
        }
      }
      .onFailure { error -> _commentsError.value = error.message ?: "Failed to load comments" }
    _isLoadingComments.value = false
  }
}

fun GistViewModel.postComment(gistId: String, body: String, onComplete: () -> Unit = {}) {
  if (body.isBlank()) return
  ensureObservingComments(gistId)
  viewModelScope.launch {
    _isPostingComment.value = true
    _commentsError.value = null
    val result = repository.postGistComment(gistId, body)
    result
      .onSuccess { newComment ->
        if (repository.gistCommentDao == null) {
          _commentsList.value = _commentsList.value + newComment
        } else {
          syncCommentsSnapshotFromRoom(gistId)
          val id = newComment.id
          if (id != null && _commentSyncStates.value[id] == CommentSyncBadgeState.PENDING_UPLOAD) {
            _statusMessage.value = "Comment saved locally — will sync automatically"
          }
        }
        onComplete()
      }
      .onFailure { error -> _commentsError.value = error.message ?: "Failed to post comment" }
    _isPostingComment.value = false
  }
}

fun GistViewModel.updateComment(
  gistId: String,
  commentId: Long,
  body: String,
  onComplete: () -> Unit = {},
) {
  if (body.isBlank()) return
  ensureObservingComments(gistId)
  viewModelScope.launch {
    _isPostingComment.value = true
    _commentsError.value = null
    val result = repository.updateGistComment(gistId, commentId, body)
    result
      .onSuccess { updated ->
        if (repository.gistCommentDao == null) {
          _commentsList.value =
            _commentsList.value.map { existing ->
              if (existing.id == commentId) updated else existing
            }
        } else {
          syncCommentsSnapshotFromRoom(gistId)
          val id = updated.id
          if (id != null && _commentSyncStates.value[id] != CommentSyncBadgeState.SYNCED) {
            _statusMessage.value = "Comment edit saved locally — will sync automatically"
          }
        }
        onComplete()
      }
      .onFailure { error -> _commentsError.value = error.message ?: "Failed to update comment" }
    _isPostingComment.value = false
  }
}

fun GistViewModel.deleteComment(gistId: String, commentId: Long) {
  ensureObservingComments(gistId)
  viewModelScope.launch {
    _commentsError.value = null
    val result = repository.deleteGistComment(gistId, commentId)
    result
      .onSuccess {
        if (repository.gistCommentDao == null) {
          _commentsList.value = _commentsList.value.filter { it.id != commentId }
        } else {
          syncCommentsSnapshotFromRoom(gistId)
        }
      }
      .onFailure { error -> _commentsError.value = error.message ?: "Failed to delete comment" }
  }
}

fun GistViewModel.clearCommentsState() {
  _commentsObservationJob?.cancel()
  _commentsObservationJob = null
  _observedCommentsGistId = null
  _commentsList.value = emptyList()
  _commentSyncStates.value = emptyMap()
  _commentsError.value = null
  _isLoadingComments.value = false
  _isPostingComment.value = false
}
