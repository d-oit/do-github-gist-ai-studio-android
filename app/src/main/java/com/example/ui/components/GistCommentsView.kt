package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.CommentSyncBadgeState
import com.example.data.remote.model.GistCommentResponse

@Composable
fun GistCommentsView(
  comments: List<GistCommentResponse>,
  isLoading: Boolean,
  errorMessage: String?,
  isPosting: Boolean,
  currentUserLogin: String,
  onPostComment: (String) -> Unit,
  onDeleteComment: (Long) -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
  onUpdateComment: ((Long, String) -> Unit)? = null,
  commentSyncStates: Map<Long, CommentSyncBadgeState> = emptyMap(),
  isOffline: Boolean = false,
  isLocalOnlyGist: Boolean = false,
) {
  var commentInputText by remember { mutableStateOf("") }
  var editingCommentId by remember { mutableStateOf<Long?>(null) }
  var editingCommentBody by remember { mutableStateOf("") }
  val pendingCount =
    remember(commentSyncStates) {
      commentSyncStates.values.count { it != CommentSyncBadgeState.SYNCED }
    }

  Column(
    modifier = modifier.fillMaxWidth().testTag("gist_comments_view"),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // Offline / Local Draft / Pending Background Sync Banner
    if (isLocalOnlyGist || isOffline || pendingCount > 0) {
      val bannerText =
        when {
          isLocalOnlyGist -> stringResource(R.string.comments_local_draft_notice)
          pendingCount > 0 -> stringResource(R.string.comments_pending_banner, pendingCount)
          else -> stringResource(R.string.comments_offline_notice)
        }
      Surface(
        modifier = Modifier.fillMaxWidth().testTag("comments_pending_sync_banner"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector =
              if (pendingCount > 0) Icons.Default.CloudUpload else Icons.Default.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = bannerText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            lineHeight = 16.sp,
          )
        }
      }
    }

    // Comment Composer Card
    Card(
      modifier = Modifier.fillMaxWidth().testTag("comment_composer_card"),
      shape = RoundedCornerShape(12.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = borderButtonStroke(),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Text(
          text = "Add a Comment",
          fontSize = 14.sp,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
          value = commentInputText,
          onValueChange = { commentInputText = it },
          placeholder = { Text(stringResource(R.string.comments_input_placeholder)) },
          modifier = Modifier.fillMaxWidth().height(88.dp).testTag("comment_input"),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedContainerColor = MaterialTheme.colorScheme.surface,
              unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
          shape = RoundedCornerShape(8.dp),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Button(
            onClick = {
              if (commentInputText.isNotBlank()) {
                val textToSubmit = commentInputText
                onPostComment(textToSubmit)
                commentInputText = ""
              }
            },
            enabled = commentInputText.isNotBlank() && !isPosting,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.height(48.dp).testTag("comment_submit_button"),
          ) {
            if (isPosting) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.comments_posting))
            } else {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = stringResource(R.string.comments_submit_button),
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.comments_submit_button), fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // Loading State
    if (isLoading) {
      Box(
        modifier = Modifier.fillMaxWidth().padding(24.dp).testTag("comments_loading_indicator"),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
      }
    }

    // Error State
    if (errorMessage != null) {
      Card(
        modifier = Modifier.fillMaxWidth().testTag("comments_error_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(12.dp),
      ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = errorMessage,
              fontSize = 13.sp,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
          Button(
            onClick = onRetry,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onErrorContainer,
                contentColor = MaterialTheme.colorScheme.errorContainer,
              ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.height(48.dp).testTag("comments_retry_button"),
          ) {
            Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    }

    // Empty State
    if (comments.isEmpty() && !isLoading && errorMessage == null) {
      Card(
        modifier = Modifier.fillMaxWidth().testTag("comments_empty_state"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = borderButtonStroke(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(32.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(
            imageVector = Icons.Default.ChatBubbleOutline,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
          )
          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = stringResource(R.string.comments_empty_title),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            text = stringResource(R.string.comments_empty_desc),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 18.sp,
          )
        }
      }
    }

    // Comments List
    comments.forEach { comment ->
      val commentId = comment.id
      val syncBadgeState = commentId?.let { commentSyncStates[it] } ?: CommentSyncBadgeState.SYNCED
      val isLocalPending =
        syncBadgeState == CommentSyncBadgeState.PENDING_UPLOAD ||
          (commentId != null && commentId < 0L)
      val isAuthor =
        commentId != null &&
          (isLocalPending ||
            (comment.user?.login != null &&
              comment.user.login.equals(currentUserLogin, ignoreCase = true)))
      val isEditingThis = commentId != null && editingCommentId == commentId

      Card(
        modifier = Modifier.fillMaxWidth().testTag("gist_comment_item_${commentId ?: 0}"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = borderButtonStroke(),
      ) {
        Column(modifier = Modifier.padding(16.dp)) {
          // Author Header
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier =
                Modifier.size(32.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = "@${comment.user?.login ?: "anonymous"}",
                  fontWeight = FontWeight.Bold,
                  fontSize = 13.sp,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                if (commentId != null && syncBadgeState != CommentSyncBadgeState.SYNCED) {
                  CommentSyncBadgePill(commentId = commentId, state = syncBadgeState)
                }
              }
              if (!comment.createdAt.isNullOrBlank()) {
                Text(
                  text = comment.createdAt.substringBefore("T"),
                  fontSize = 11.sp,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            if (isAuthor) {
              if (onUpdateComment != null && !isEditingThis) {
                IconButton(
                  onClick = {
                    editingCommentId = commentId
                    editingCommentBody = comment.body.orEmpty()
                  },
                  modifier = Modifier.size(48.dp).testTag("edit_comment_$commentId"),
                ) {
                  Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = stringResource(R.string.comments_edit_desc),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              IconButton(
                onClick = { onDeleteComment(commentId) },
                modifier = Modifier.size(48.dp).testTag("delete_comment_$commentId"),
              ) {
                Icon(
                  imageVector = Icons.Default.Delete,
                  contentDescription = stringResource(R.string.comments_delete_desc),
                  tint = MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))

          if (isEditingThis && onUpdateComment != null) {
            OutlinedTextField(
              value = editingCommentBody,
              onValueChange = { editingCommentBody = it },
              placeholder = { Text(stringResource(R.string.comments_edit_placeholder)) },
              modifier =
                Modifier.fillMaxWidth().height(80.dp).testTag("edit_comment_input_$commentId"),
              shape = RoundedCornerShape(8.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedButton(
                onClick = {
                  editingCommentId = null
                  editingCommentBody = ""
                },
                modifier = Modifier.height(48.dp).testTag("cancel_edit_comment_$commentId"),
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(stringResource(R.string.comments_cancel_edit))
              }
              Button(
                onClick = {
                  val trimmed = editingCommentBody.trim()
                  if (trimmed.isNotEmpty()) {
                    onUpdateComment(commentId, trimmed)
                    editingCommentId = null
                    editingCommentBody = ""
                  }
                },
                enabled = editingCommentBody.isNotBlank() && !isPosting,
                modifier = Modifier.height(48.dp).testTag("save_edit_comment_$commentId"),
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(stringResource(R.string.comments_save_edit), fontWeight = FontWeight.Bold)
              }
            }
          } else {
            // Body with markdown
            MarkdownText(text = comment.body.orEmpty(), modifier = Modifier.fillMaxWidth())
          }
        }
      }
    }
  }
}

@Composable
private fun CommentSyncBadgePill(commentId: Long, state: CommentSyncBadgeState) {
  val isPendingUpload = state == CommentSyncBadgeState.PENDING_UPLOAD
  val containerColor =
    if (isPendingUpload) MaterialTheme.colorScheme.tertiaryContainer
    else MaterialTheme.colorScheme.secondaryContainer
  val contentColor =
    if (isPendingUpload) MaterialTheme.colorScheme.onTertiaryContainer
    else MaterialTheme.colorScheme.onSecondaryContainer
  val label =
    if (isPendingUpload) stringResource(R.string.comments_badge_pending_sync)
    else stringResource(R.string.comments_badge_edit_pending)
  val icon = if (isPendingUpload) Icons.Default.CloudUpload else Icons.Default.Schedule

  Surface(
    shape = RoundedCornerShape(6.dp),
    color = containerColor,
    modifier = Modifier.testTag("comment_sync_badge_$commentId"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = contentColor,
        modifier = Modifier.size(11.dp),
      )
      Spacer(modifier = Modifier.width(3.dp))
      Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = contentColor)
    }
  }
}
