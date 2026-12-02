package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.remote.model.GistCommentResponse
import com.example.data.remote.model.GistOwnerResponse

/** Sync badge classification for displaying a comment's local/remote state in the UI. */
enum class CommentSyncBadgeState {
  SYNCED,
  PENDING_UPLOAD,
  PENDING_EDIT,
}

/**
 * Local Room representation of a Gist discussion comment supporting offline caching and background
 * synchronization with the GitHub Gists Comments API.
 *
 * Local-only comments created offline use unique negative IDs until pushed to GitHub, at which
 * point the row is atomically replaced with the server-assigned positive GitHub comment ID.
 */
@Entity(tableName = "gist_comments", indices = [Index(value = ["gistId"])])
data class GistCommentEntity(
  @PrimaryKey val id: Long,
  val gistId: String,
  val nodeId: String = "",
  val url: String = "",
  val body: String,
  val authorLogin: String,
  val authorId: Int = 0,
  val authorAvatarUrl: String = "",
  val createdAt: String,
  val updatedAt: String,
  val isLocalOnly: Boolean = false,
  val isDirty: Boolean = false,
  val isDeleted: Boolean = false,
)

fun GistCommentEntity.toSyncBadgeState(): CommentSyncBadgeState =
  when {
    isLocalOnly -> CommentSyncBadgeState.PENDING_UPLOAD
    isDirty -> CommentSyncBadgeState.PENDING_EDIT
    else -> CommentSyncBadgeState.SYNCED
  }

fun GistCommentEntity.toCommentResponse(): GistCommentResponse =
  GistCommentResponse(
    id = id,
    nodeId = nodeId,
    url = url,
    body = body,
    user =
      GistOwnerResponse(
        login = authorLogin.ifBlank { "anonymous" },
        id = authorId,
        avatarUrl = authorAvatarUrl,
      ),
    createdAt = createdAt,
    updatedAt = updatedAt,
  )

fun GistCommentResponse.toEntity(
  gistId: String,
  isLocalOnly: Boolean = false,
  isDirty: Boolean = false,
  isDeleted: Boolean = false,
): GistCommentEntity? {
  val resolvedId = id ?: return null
  return GistCommentEntity(
    id = resolvedId,
    gistId = gistId,
    nodeId = nodeId.orEmpty(),
    url = url.orEmpty(),
    body = body.orEmpty(),
    authorLogin = user?.login.orEmpty().ifBlank { "anonymous" },
    authorId = user?.id ?: 0,
    authorAvatarUrl = user?.avatarUrl.orEmpty(),
    createdAt = createdAt.orEmpty(),
    updatedAt = updatedAt ?: createdAt.orEmpty(),
    isLocalOnly = isLocalOnly,
    isDirty = isDirty,
    isDeleted = isDeleted,
  )
}
