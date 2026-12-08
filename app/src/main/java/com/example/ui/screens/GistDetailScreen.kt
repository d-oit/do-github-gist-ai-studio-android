package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.GistWithFiles
import com.example.ui.components.DetailFileItemCard
import com.example.ui.components.DetailRevisionsTabSection
import com.example.ui.components.DetailedCreationInfoCard
import com.example.ui.components.GistCommentsView
import com.example.ui.components.GistDetailBottomBar
import com.example.ui.components.GistDetailTopBar
import com.example.ui.components.GistShareExportBottomSheet
import com.example.ui.components.GistSyncStateIndicator
import com.example.ui.components.borderButtonStroke
import com.example.ui.components.buildRevisionFileDiffs
import com.example.ui.util.GistExportShareHelper
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.clearCommentsState
import com.example.ui.viewmodel.clearPreviewRevisionState
import com.example.ui.viewmodel.deleteComment
import com.example.ui.viewmodel.loadComments
import com.example.ui.viewmodel.loadGistHistory
import com.example.ui.viewmodel.loadMoreGistHistory
import com.example.ui.viewmodel.postComment
import com.example.ui.viewmodel.selectBaseRevision
import com.example.ui.viewmodel.selectRevision
import com.example.ui.viewmodel.stepToAdjacentRevision
import com.example.ui.viewmodel.updateComment

@Composable
fun GistDetailScreen(
  gistId: String,
  viewModel: GistViewModel,
  modifier: Modifier = Modifier,
  onBack: () -> Unit = {},
  onEdit: () -> Unit = {},
  onDelete: () -> Unit = {},
  onTogglePin: () -> Unit = {},
  onToggleStar: () -> Unit = {},
) {
  val gists by viewModel.gists.collectAsStateWithLifecycle()
  val item = gists.find { it.gist.id == gistId }

  if (item == null) {
    Box(
      modifier = modifier.fillMaxSize().testTag("gist_not_found"),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "Gist not found",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  } else {
    GistDetailScreen(
      item = item,
      viewModel = viewModel,
      onBack = onBack,
      onEdit = onEdit,
      onDelete = onDelete,
      onTogglePin = onTogglePin,
      onToggleStar = onToggleStar,
      modifier = modifier,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GistDetailScreen(
  item: GistWithFiles,
  viewModel: GistViewModel? = null,
  onBack: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  onTogglePin: () -> Unit,
  onToggleStar: () -> Unit,
  onFork: (() -> Unit)? = null,
  isForking: Boolean = false,
  modifier: Modifier = Modifier,
) {
  var activeDetailTab by remember { mutableStateOf("files") }
  var diffViewMode by remember { mutableStateOf("unified") }
  var showShareSheet by remember { mutableStateOf(false) }

  val historyList = viewModel?.historyList?.collectAsStateWithLifecycle()?.value
  val isLoadingHistory = viewModel?.isLoadingHistory?.collectAsStateWithLifecycle()?.value ?: false
  val isLoadingMoreHistory =
    viewModel?.isLoadingMoreHistory?.collectAsStateWithLifecycle()?.value ?: false
  val hasMoreHistoryPages =
    viewModel?.hasMoreHistoryPages?.collectAsStateWithLifecycle()?.value ?: false
  val historyError = viewModel?.historyError?.collectAsStateWithLifecycle()?.value

  val selectedRevisionSha = viewModel?.selectedRevisionSha?.collectAsStateWithLifecycle()?.value
  val compareBaseRevisionSha =
    viewModel?.compareBaseRevisionSha?.collectAsStateWithLifecycle()?.value
  val currentRevisionGist = viewModel?.currentRevisionGist?.collectAsStateWithLifecycle()?.value
  val parentRevisionGist = viewModel?.parentRevisionGist?.collectAsStateWithLifecycle()?.value
  val isLoadingRevisionContent =
    viewModel?.isLoadingRevisionContent?.collectAsStateWithLifecycle()?.value ?: false
  val revisionContentError = viewModel?.revisionContentError?.collectAsStateWithLifecycle()?.value

  val commentsList = viewModel?.commentsList?.collectAsStateWithLifecycle()?.value ?: emptyList()
  val commentSyncStates =
    viewModel?.commentSyncStates?.collectAsStateWithLifecycle()?.value ?: emptyMap()
  val isLoadingComments =
    viewModel?.isLoadingComments?.collectAsStateWithLifecycle()?.value ?: false
  val commentsError = viewModel?.commentsError?.collectAsStateWithLifecycle()?.value
  val isPostingComment = viewModel?.isPostingComment?.collectAsStateWithLifecycle()?.value ?: false
  val ownerLogin = viewModel?.ownerLogin?.collectAsStateWithLifecycle()?.value ?: ""
  val isOnline = viewModel?.isOnline?.collectAsStateWithLifecycle()?.value ?: true
  val isOfflineOnly = viewModel?.isOfflineOnly?.collectAsStateWithLifecycle()?.value ?: false

  LaunchedEffect(item.gist.id, activeDetailTab) {
    if (activeDetailTab == "revisions" && viewModel != null) {
      if (item.gist.isLocalOnly) {
        viewModel.clearPreviewRevisionState()
      } else {
        viewModel.loadGistHistory(item.gist.id)
      }
    } else if (activeDetailTab == "comments" && viewModel != null) {
      viewModel.loadComments(item.gist.id)
    }
  }

  DisposableEffect(item.gist.id) {
    onDispose {
      viewModel?.clearPreviewRevisionState()
      viewModel?.clearCommentsState()
    }
  }

  val revisionFileDiffs =
    remember(currentRevisionGist, parentRevisionGist) {
      buildRevisionFileDiffs(baseGist = parentRevisionGist, targetGist = currentRevisionGist)
    }
  val filesToCompare =
    remember(revisionFileDiffs) {
      revisionFileDiffs.map { Triple(it.filename, it.oldContent, it.newContent) }
    }

  if (showShareSheet) {
    val context = androidx.compose.ui.platform.LocalContext.current
    GistShareExportBottomSheet(
      item = item,
      onShareText = {
        GistExportShareHelper.shareGistText(context, item)
        showShareSheet = false
      },
      onExportZip = {
        GistExportShareHelper.shareGistZip(context, item)
        showShareSheet = false
      },
      onCopyLink = {
        val clipboard =
          context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText("Gist Link", item.gist.htmlUrl)
        clipboard?.setPrimaryClip(clip)
        showShareSheet = false
      },
      onDismiss = { showShareSheet = false },
    )
  }

  Scaffold(
    topBar = {
      GistDetailTopBar(
        item = item,
        showBackArrow = true,
        onBack = onBack,
        hasViewModel = viewModel != null,
        activeDetailTab = activeDetailTab,
        onToggleRevisions = {
          activeDetailTab = if (activeDetailTab == "files") "revisions" else "files"
          if (activeDetailTab == "revisions") {
            viewModel?.selectRevision(item.gist.id, null)
          }
        },
        onFork = onFork,
        isForking = isForking,
        onToggleStar = onToggleStar,
        onTogglePin = onTogglePin,
        onShare = { showShareSheet = true },
      )
    },
    bottomBar = {
      GistDetailBottomBar(onDelete = onDelete, onEdit = onEdit, editButtonText = "Edit Draft")
    },
    containerColor = MaterialTheme.colorScheme.background,
    modifier = modifier.fillMaxSize().testTag("gist_detail_screen"),
  ) { innerPadding ->
    LazyColumn(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .padding(horizontal = 16.dp)
          .testTag("detail_screen_lazy_column"),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item { Spacer(modifier = Modifier.height(8.dp)) }

      // Creator and Timestamps info card
      item { DetailedCreationInfoCard(item = item) }

      // Sync state banner indicator
      item {
        GistSyncStateIndicator(
          isLocalOnly = item.gist.isLocalOnly,
          isDirty = item.gist.isDirty,
          isDeleted = item.gist.isDeleted,
          compact = false,
        )
      }

      // Auto-Decrypted Security Status Banner
      item {
        Card(
          modifier = Modifier.fillMaxWidth().testTag("detail_decrypted_banner"),
          shape = RoundedCornerShape(12.dp),
          border =
            androidx.compose.foundation.BorderStroke(
              1.dp,
              MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f),
            ),
          colors =
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Default.LockOpen,
              contentDescription = "Auto-Decrypted",
              tint = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "AES-256 Encrypted in Room Storage • Automatically Decrypted for Display",
              fontSize = 11.sp,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
        }
      }

      // Description & Tags card
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          border = borderButtonStroke(),
          shape = RoundedCornerShape(12.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Description",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector =
                    if (item.gist.isPublic) Icons.Default.Public else Icons.Default.Lock,
                  contentDescription = "Visibility",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = if (item.gist.isPublic) "Public" else "Private",
                  fontSize = 11.sp,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text =
                item.gist.description?.ifEmpty { "No description provided" }
                  ?: "No description provided",
              fontSize = 14.sp,
              color = MaterialTheme.colorScheme.onSurface,
              lineHeight = 20.sp,
            )

            if (item.gist.tags.isNotEmpty()) {
              Spacer(modifier = Modifier.height(12.dp))
              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                item.gist.tags.forEach { tag ->
                  Box(
                    modifier =
                      Modifier.background(
                          MaterialTheme.colorScheme.secondaryContainer,
                          RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("gist_detail_tag_$tag"),
                  ) {
                    Text(
                      text = "#$tag",
                      fontSize = 11.sp,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Tab selector: Files vs Revisions (synced only) vs Comments (always available offline-first)
      if (viewModel != null) {
        item {
          val availableTabs =
            if (item.gist.isLocalOnly) {
              listOf(
                "Files" to Icons.Default.Description,
                "Comments" to Icons.Default.ChatBubbleOutline,
              )
            } else {
              listOf(
                "Files" to Icons.Default.Description,
                "Revisions" to Icons.Default.History,
                "Comments" to Icons.Default.ChatBubbleOutline,
              )
            }
          @OptIn(ExperimentalLayoutApi::class)
          FlowRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            availableTabs.forEach { (tabName, icon) ->
              val isSelected = activeDetailTab == tabName.lowercase()
              Row(
                modifier =
                  Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                      if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                      else Color.Transparent,
                    )
                    .border(
                      1.dp,
                      if (isSelected) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.outlineVariant,
                      RoundedCornerShape(8.dp),
                    )
                    .clickable {
                      activeDetailTab = tabName.lowercase()
                      if (tabName.lowercase() == "revisions") {
                        viewModel.selectRevision(item.gist.id, null)
                      }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("detail_tab_${tabName.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = icon,
                  contentDescription = tabName,
                  tint =
                    if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = tabName,
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Bold,
                  color =
                    if (isSelected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }

      when (activeDetailTab) {
        "files" -> {
          // Display all files
          items(item.files) { file ->
            DetailFileItemCard(
              file = file,
              isLocalOnly = item.gist.isLocalOnly,
              isDirty = item.gist.isDirty,
              isDeleted = item.gist.isDeleted,
            )
          }
        }
        "revisions" -> {
          // Revisions tab content
          item {
            DetailRevisionsTabSection(
              selectedRevisionSha = selectedRevisionSha,
              isLoadingHistory = isLoadingHistory,
              historyError = historyError,
              historyList = historyList,
              defaultOwnerLogin = item.gist.ownerLogin,
              onSelectRevision = { sha -> viewModel?.selectRevision(item.gist.id, sha) },
              diffViewMode = diffViewMode,
              onDiffViewModeChange = { diffViewMode = it },
              isLoadingRevisionContent = isLoadingRevisionContent,
              revisionContentError = revisionContentError,
              filesToCompare = filesToCompare,
              compareBaseRevisionSha = compareBaseRevisionSha,
              revisionFileDiffs = revisionFileDiffs,
              hasMoreHistory = hasMoreHistoryPages,
              isLoadingMoreHistory = isLoadingMoreHistory,
              onRetryHistory = { viewModel?.loadGistHistory(item.gist.id) },
              onLoadMoreHistory = { viewModel?.loadMoreGistHistory(item.gist.id) },
              onSelectBaseRevision = { baseSha ->
                viewModel?.selectBaseRevision(item.gist.id, baseSha)
              },
              onStepRevision = { older ->
                viewModel?.stepToAdjacentRevision(item.gist.id, older = older)
              },
              onRetryRevisionContent = {
                selectedRevisionSha?.let { sha ->
                  viewModel?.selectRevision(
                    gistId = item.gist.id,
                    sha = sha,
                    baseSha = compareBaseRevisionSha,
                  )
                }
              },
            )
          }
        }
        "comments" -> {
          // Comments tab content
          item {
            GistCommentsView(
              comments = commentsList,
              isLoading = isLoadingComments,
              errorMessage = commentsError,
              isPosting = isPostingComment,
              currentUserLogin = ownerLogin,
              onPostComment = { body -> viewModel?.postComment(item.gist.id, body) },
              onDeleteComment = { commentId -> viewModel?.deleteComment(item.gist.id, commentId) },
              onRetry = { viewModel?.loadComments(item.gist.id) },
              onUpdateComment = { commentId, body ->
                viewModel?.updateComment(item.gist.id, commentId, body)
              },
              commentSyncStates = commentSyncStates,
              isOffline = !isOnline || isOfflineOnly,
              isLocalOnlyGist = item.gist.isLocalOnly,
            )
          }
        }
      }

      item { Spacer(modifier = Modifier.height(16.dp)) }
    }
  }
}
