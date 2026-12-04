package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.entity.GistWithFiles
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StarAmber
import com.example.ui.viewmodel.clearPreviewRevisionState
import com.example.ui.viewmodel.loadGistHistory
import com.example.ui.viewmodel.loadMoreGistHistory
import com.example.ui.viewmodel.selectBaseRevision
import com.example.ui.viewmodel.selectRevision
import com.example.ui.viewmodel.stepToAdjacentRevision

@Composable
fun GistPreviewDialog(
  show: Boolean,
  item: GistWithFiles?,
  viewModel: com.example.ui.viewmodel.GistViewModel,
  onDismiss: () -> Unit,
) {
  if (!show || item == null) return

  val allGists by viewModel.gists.collectAsStateWithLifecycle()
  val liveItem = allGists.find { it.gist.id == item.gist.id } ?: item
  val historyList by viewModel.historyList.collectAsStateWithLifecycle()
  val isLoadingHistory by viewModel.isLoadingHistory.collectAsStateWithLifecycle()
  val isLoadingMoreHistory by viewModel.isLoadingMoreHistory.collectAsStateWithLifecycle()
  val hasMoreHistoryPages by viewModel.hasMoreHistoryPages.collectAsStateWithLifecycle()
  val historyError by viewModel.historyError.collectAsStateWithLifecycle()

  val selectedRevisionSha by viewModel.selectedRevisionSha.collectAsStateWithLifecycle()
  val compareBaseRevisionSha by viewModel.compareBaseRevisionSha.collectAsStateWithLifecycle()
  val currentRevisionGist by viewModel.currentRevisionGist.collectAsStateWithLifecycle()
  val parentRevisionGist by viewModel.parentRevisionGist.collectAsStateWithLifecycle()
  val isLoadingRevisionContent by viewModel.isLoadingRevisionContent.collectAsStateWithLifecycle()
  val revisionContentError by viewModel.revisionContentError.collectAsStateWithLifecycle()

  var activeTab by remember { mutableStateOf("files") }
  var diffViewMode by remember { mutableStateOf("unified") } // "unified" or "split"

  LaunchedEffect(item.gist.id) {
    if (item.gist.isLocalOnly) {
      viewModel.clearPreviewRevisionState()
    } else {
      viewModel.loadGistHistory(item.gist.id)
    }
  }

  DisposableEffect(item.gist.id) { onDispose { viewModel.clearPreviewRevisionState() } }

  val revisionFileDiffs =
    remember(currentRevisionGist, parentRevisionGist) {
      buildRevisionFileDiffs(baseGist = parentRevisionGist, targetGist = currentRevisionGist)
    }
  val filesToCompare =
    remember(revisionFileDiffs) {
      revisionFileDiffs.map { Triple(it.filename, it.oldContent, it.newContent) }
    }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    Surface(
      modifier =
        Modifier.fillMaxSize()
          .background(MaterialTheme.colorScheme.background)
          .statusBarsPadding()
          .navigationBarsPadding()
          .testTag("gist_preview_dialog"),
      color = MaterialTheme.colorScheme.background,
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Gist Snippet Preview",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = { viewModel.toggleStar(liveItem.gist.id) },
              modifier = Modifier.testTag("preview_star_button_${liveItem.gist.id}"),
            ) {
              Icon(
                imageVector =
                  if (liveItem.gist.isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription =
                  stringResource(
                    if (liveItem.gist.isStarred) R.string.star_action_unstar
                    else R.string.star_action_star,
                  ),
                tint =
                  if (liveItem.gist.isStarred) StarAmber
                  else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.testTag("close_preview_dialog_button"),
            ) {
              Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
            }
          }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Navigation Tabs (Files / Revisions)
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          listOf("Files" to Icons.Default.Description, "Revisions" to Icons.Default.History)
            .forEach { (tabName, icon) ->
              val isSelected = activeTab == tabName.lowercase()
              Row(
                modifier =
                  Modifier.clip(RoundedCornerShape(8.dp))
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
                      activeTab = tabName.lowercase()
                      if (tabName.lowercase() == "revisions") {
                        viewModel.selectRevision(item.gist.id, null)
                      }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("preview_tab_${tabName.lowercase()}"),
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

        Spacer(modifier = Modifier.height(12.dp))

        if (activeTab == "files") {
          LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            item { DetailedCreationInfoCard(item = item) }

            item {
              Column {
                Text(
                  text = "Description",
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = item.gist.description ?: "No description provided",
                  fontSize = 14.sp,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(bottom = 8.dp),
                )
              }
            }

            items(item.files.size) { idx ->
              val file = item.files[idx]
              val isMarkdown =
                file.filename.endsWith(".md", ignoreCase = true) ||
                  file.filename.endsWith(".markdown", ignoreCase = true)

              var previewMode by remember { mutableStateOf(if (isMarkdown) "markdown" else "raw") }

              Card(
                modifier = Modifier.fillMaxWidth(),
                border = borderButtonStroke(),
                shape = RoundedCornerShape(12.dp),
                colors =
                  CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              ) {
                Column(modifier = Modifier.padding(12.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.weight(1f),
                    ) {
                      Text(
                        text = file.filename,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Spacer(modifier = Modifier.width(8.dp))
                      GistFileSyncStateIndicator(
                        isLocalOnly = item.gist.isLocalOnly,
                        isDirty = item.gist.isDirty,
                        isDeleted = item.gist.isDeleted,
                        compact = true,
                        modifier = Modifier.testTag("preview_file_sync_indicator_${file.filename}"),
                      )
                    }

                    if (isMarkdown) {
                      Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        TextButton(
                          onClick = { previewMode = "raw" },
                          modifier = Modifier.height(32.dp),
                        ) {
                          Text(
                            text = "Raw",
                            fontSize = 11.sp,
                            fontWeight =
                              if (previewMode == "raw") FontWeight.Bold else FontWeight.Normal,
                            color =
                              if (previewMode == "raw") MaterialTheme.colorScheme.primary
                              else MaterialTheme.colorScheme.onSurfaceVariant,
                          )
                        }
                        TextButton(
                          onClick = { previewMode = "markdown" },
                          modifier = Modifier.height(32.dp),
                        ) {
                          Text(
                            text = "Markdown",
                            fontSize = 11.sp,
                            fontWeight =
                              if (previewMode == "markdown") FontWeight.Bold else FontWeight.Normal,
                            color =
                              if (previewMode == "markdown") MaterialTheme.colorScheme.primary
                              else MaterialTheme.colorScheme.onSurfaceVariant,
                          )
                        }
                      }
                    }
                  }

                  Spacer(modifier = Modifier.height(8.dp))

                  if (isMarkdown && previewMode == "markdown") {
                    Surface(
                      modifier =
                        Modifier.fillMaxWidth()
                          .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(8.dp),
                          )
                          .padding(8.dp),
                      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                      shape = RoundedCornerShape(8.dp),
                    ) {
                      MarkdownText(text = file.content)
                    }
                  } else {
                    Surface(
                      modifier =
                        Modifier.fillMaxWidth()
                          .heightIn(min = 100.dp, max = 400.dp)
                          .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(8.dp),
                          ),
                      shape = RoundedCornerShape(8.dp),
                      color = Color(0xFF1E1E1E),
                    ) {
                      LazyColumn(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        item {
                          val highlightedText =
                            remember(file.content, file.filename) {
                              SyntaxHighlighter.highlight(
                                text = file.content.ifEmpty { "// Empty content" },
                                filename = file.filename,
                              )
                            }
                          Text(
                            text = highlightedText,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        } else {
          // Revisions Tab
          val currentRevisionSha = selectedRevisionSha
          if (currentRevisionSha == null) {
            if (isLoadingHistory) {
              Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
              }
            } else if (historyError != null) {
              Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
              ) {
                RevisionErrorCard(
                  message = historyError ?: "",
                  testTag = "preview_revisions_error",
                  retryTag = "revision_retry_button",
                  onRetry = { viewModel.loadGistHistory(item.gist.id) },
                )
              }
            } else {
              val hist = historyList
              if (hist != null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                  RevisionHistoryListView(
                    historyList = hist,
                    defaultOwnerLogin = item.gist.ownerLogin,
                    onSelectRevision = { viewModel.selectRevision(item.gist.id, it) },
                    hasMoreHistory = hasMoreHistoryPages,
                    isLoadingMoreHistory = isLoadingMoreHistory,
                    onLoadMoreHistory = { viewModel.loadMoreGistHistory(item.gist.id) },
                    useLazyContainer = true,
                  )
                }
              }
            }
          } else {
            // Detailed revision view
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
              DetailedRevisionChangesView(
                selectedRevisionSha = currentRevisionSha,
                diffViewMode = diffViewMode,
                onDiffViewModeChange = { diffViewMode = it },
                isLoadingRevisionContent = isLoadingRevisionContent,
                revisionContentError = revisionContentError,
                filesToCompare = filesToCompare,
                onBack = { viewModel.selectRevision(item.gist.id, null) },
                historyList = historyList.orEmpty(),
                compareBaseRevisionSha = compareBaseRevisionSha,
                revisionFileDiffs = revisionFileDiffs,
                defaultOwnerLogin = item.gist.ownerLogin,
                onSelectBaseRevision = { baseSha ->
                  viewModel.selectBaseRevision(item.gist.id, baseSha)
                },
                onStepRevision = { older ->
                  viewModel.stepToAdjacentRevision(item.gist.id, older = older)
                },
                onRetryRevisionContent = {
                  viewModel.selectRevision(
                    gistId = item.gist.id,
                    sha = currentRevisionSha,
                    baseSha = compareBaseRevisionSha,
                  )
                },
                useLazyContainer = true,
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = if (item.gist.isPublic) Icons.Default.Public else Icons.Default.Lock,
              contentDescription = "Visibility",
              tint = MaterialTheme.colorScheme.outline,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (item.gist.isPublic) "Public Gist" else "Private Gist",
              fontSize = 12.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Button(
            onClick = onDismiss,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("preview_done_button"),
          ) {
            Text("Done", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}
