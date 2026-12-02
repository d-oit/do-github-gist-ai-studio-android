package com.example.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.GistWithFiles
import com.example.data.repository.ConflictGistData
import com.example.data.repository.ConflictResolutionStrategy
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.TokenVerificationState
import com.example.ui.viewmodel.analyzeGistContent
import com.example.ui.viewmodel.clearAiAnalysis
import com.example.ui.viewmodel.clearAutoSavedDraft
import com.example.ui.viewmodel.clearConfig
import com.example.ui.viewmodel.dismissConflict
import com.example.ui.viewmodel.getAutoSavedDraft
import com.example.ui.viewmodel.resolveConflict
import com.example.ui.viewmodel.saveAutoSavedDraft
import com.example.ui.viewmodel.updateToken
import com.example.ui.viewmodel.validateAndFetchProfile

data class DraftEditorOverlayState(
  val show: Boolean,
  val editingGistId: String?,
  val description: String,
  val files: List<Pair<String, String>>,
  val isPublic: Boolean,
  val isPinned: Boolean,
  val tags: List<String>,
  val sessionNonce: Long = 0L,
)

@Composable
fun GistHubModalOverlays(
  viewModel: GistViewModel,
  editorState: DraftEditorOverlayState,
  onDismissEditor: () -> Unit,
  aiAnalysis: GistAiAnalysis?,
  isAnalyzingGist: Boolean,
  previewGist: GistWithFiles?,
  onDismissPreview: () -> Unit,
  gistIdToDelete: String?,
  onConfirmDelete: (String) -> Unit,
  onDismissDelete: () -> Unit,
  showAuthDialog: Boolean,
  token: String,
  ownerLogin: String,
  tokenVerificationState: TokenVerificationState,
  isFetchingProfile: Boolean,
  onDismissAuthDialog: () -> Unit,
  showDirectImportDialog: Boolean,
  isDirectImporting: Boolean,
  onDirectImport: (String) -> Unit,
  onDismissDirectImport: () -> Unit,
  activeConflict: ConflictGistData?,
  isResolvingConflict: Boolean,
  isForking: String?,
) {
  if (editorState.show) {
    key(editorState.editingGistId, editorState.sessionNonce) {
      DraftEditorDialog(
        show = editorState.show,
        editingGistId = editorState.editingGistId,
        onDismiss = {
          onDismissEditor()
          viewModel.clearAiAnalysis()
        },
        initialDescription = editorState.description,
        initialFiles = editorState.files,
        initialIsPublic = editorState.isPublic,
        initialIsPinned = editorState.isPinned,
        initialTags = editorState.tags,
        isAnalyzing = isAnalyzingGist,
        aiAnalysis = aiAnalysis,
        onAnalyzeClick = { desc, filesList -> viewModel.analyzeGistContent(desc, filesList) },
        onClearAiClick = { viewModel.clearAiAnalysis() },
        onAutoSave = { desc, filesList, isPub, isPin, tagList ->
          viewModel.saveAutoSavedDraft(
            editorState.editingGistId,
            desc,
            filesList,
            isPub,
            isPin,
            tagList,
          )
        },
        onLoadAutoSave = { viewModel.getAutoSavedDraft(editorState.editingGistId) },
        onClearAutoSave = { viewModel.clearAutoSavedDraft(editorState.editingGistId) },
        onSave = { description, filesList, isPublic, isPinned, tags ->
          val editId = editorState.editingGistId
          if (editId == null) {
            viewModel.createGist(
              description = description,
              files = filesList,
              isPublic = isPublic,
              isPinned = isPinned,
              tags = tags,
            )
          } else {
            viewModel.updateGist(
              id = editId,
              description = description,
              files = filesList,
              isPublic = isPublic,
              isPinned = isPinned,
              tags = tags,
            )
          }
          onDismissEditor()
        },
      )
    }
  }

  if (previewGist != null) {
    GistPreviewDialog(
      show = true,
      item = previewGist,
      viewModel = viewModel,
      onDismiss = onDismissPreview,
    )
  }

  if (showDirectImportDialog) {
    DirectImportDialog(
      isImporting = isDirectImporting,
      onDismiss = onDismissDirectImport,
      onImport = onDirectImport,
    )
  }

  if (activeConflict != null) {
    ConflictResolutionDialog(
      conflict = activeConflict,
      isResolving = isResolvingConflict,
      onResolve = { strategy: ConflictResolutionStrategy -> viewModel.resolveConflict(strategy) },
      onDismiss = { viewModel.dismissConflict() },
    )
  }

  if (gistIdToDelete != null) {
    AlertDialog(
      onDismissRequest = onDismissDelete,
      title = {
        Text(
          text = "Delete Gist",
          fontWeight = FontWeight.Bold,
          fontSize = 18.sp,
          color = MaterialTheme.colorScheme.onSurface,
        )
      },
      text = {
        Text(
          text =
            "Are you sure you want to delete this Gist? This action cannot be undone and will permanently remove it.",
          fontSize = 14.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        TextButton(
          onClick = { onConfirmDelete(gistIdToDelete) },
          modifier = Modifier.testTag("delete_confirm_confirm"),
        ) {
          Text(
            text = "Delete",
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.error,
          )
        }
      },
      dismissButton = {
        TextButton(
          onClick = onDismissDelete,
          modifier = Modifier.testTag("delete_confirm_cancel"),
        ) {
          Text(
            text = "Cancel",
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(28.dp),
      modifier = Modifier.testTag("delete_confirm_dialog"),
    )
  }

  if (showAuthDialog) {
    AuthStatusDialog(
      show = true,
      token = token,
      ownerLogin = ownerLogin,
      verificationState = tokenVerificationState,
      isVerifying = isFetchingProfile || tokenVerificationState is TokenVerificationState.Verifying,
      onUpdateToken = { viewModel.updateToken(it) },
      onVerifyToken = { viewModel.validateAndFetchProfile() },
      onClearToken = { viewModel.clearConfig() },
      onDismiss = onDismissAuthDialog,
    )
  }

  LoadingFeedbackOverlay(
    isLoading = isFetchingProfile,
    title = "Verifying Token",
    message = "Retrieving user profile and authorization scopes from GitHub...",
  )

  LoadingFeedbackOverlay(
    isLoading = isForking != null,
    title = "Forking Gist",
    message = "Duplicating Gist to your account and saving local copy...",
  )
}
